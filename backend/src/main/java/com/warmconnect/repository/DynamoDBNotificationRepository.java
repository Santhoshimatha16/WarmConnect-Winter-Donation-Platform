package com.warmconnect.repository;

import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.Select;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@Profile("!local")
public class DynamoDBNotificationRepository implements NotificationRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String tableName;

    public DynamoDBNotificationRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.notifications-table-name:WarmConnectNotifications}")
                    String tableName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
    }

    @Override
    public boolean createIfAbsent(Notification notification) {
        try {
            dynamoDbClient.putItem(PutItemRequest.builder()
                    .tableName(tableName)
                    .item(toItem(notification))
                    .conditionExpression("attribute_not_exists(#notificationId)")
                    .expressionAttributeNames(Map.of(
                            "#notificationId", "notificationId"))
                    .build());
            return true;
        } catch (ConditionalCheckFailedException exception) {
            return false;
        }
    }

    @Override
    public List<Notification> findByRecipientId(String recipientId) {
        List<Notification> notifications = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(tableName)
                    .keyConditionExpression("#recipientId = :recipientId")
                    .expressionAttributeNames(Map.of("#recipientId", "recipientId"))
                    .expressionAttributeValues(Map.of(
                            ":recipientId", stringValue(recipientId)))
                    .consistentRead(true);
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            response.items().stream()
                    .map(this::toNotification)
                    .forEach(notifications::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());

        notifications.sort(Comparator.comparing(Notification::getCreatedAt).reversed());
        return notifications;
    }

    @Override
    public Optional<Notification> findByRecipientIdAndNotificationId(
            String recipientId,
            String notificationId) {
        Map<String, AttributeValue> item = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(tableName)
                .key(Map.of(
                        "recipientId", stringValue(recipientId),
                        "notificationId", stringValue(notificationId)))
                .consistentRead(true)
                .build()).item();
        return item == null || item.isEmpty()
                ? Optional.empty()
                : Optional.of(toNotification(item));
    }

    @Override
    public Optional<Notification> markRead(
            String recipientId,
            String notificationId,
            Instant readAt) {
        Map<String, String> names = Map.of(
                "#notificationId", "notificationId",
                "#readAt", "readAt");
        Map<String, AttributeValue> values = Map.of(
                ":readAt", stringValue(readAt.toString()));
        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(tableName)
                    .key(Map.of(
                            "recipientId", stringValue(recipientId),
                            "notificationId", stringValue(notificationId)))
                    .updateExpression("SET #readAt = :readAt")
                    .conditionExpression(
                            "attribute_exists(#notificationId) AND attribute_not_exists(#readAt)")
                    .expressionAttributeNames(names)
                    .expressionAttributeValues(values)
                    .returnValues(ReturnValue.ALL_NEW)
                    .build());
            return Optional.of(toNotification(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    @Override
    public int countUnread(String recipientId) {
        int unread = 0;
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(tableName)
                    .keyConditionExpression("#recipientId = :recipientId")
                    .filterExpression("attribute_not_exists(#readAt)")
                    .expressionAttributeNames(Map.of(
                            "#recipientId", "recipientId",
                            "#readAt", "readAt"))
                    .expressionAttributeValues(Map.of(
                            ":recipientId", stringValue(recipientId)))
                    .select(Select.COUNT)
                    .consistentRead(true);
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            unread += response.count();
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return unread;
    }

    private Map<String, AttributeValue> toItem(Notification notification) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("recipientId", stringValue(notification.getRecipientId()));
        item.put("notificationId", stringValue(notification.getNotificationId()));
        item.put("type", stringValue(notification.getType().name()));
        item.put("title", stringValue(notification.getTitle()));
        item.put("message", stringValue(notification.getMessage()));
        item.put("createdAt", stringValue(notification.getCreatedAt().toString()));
        addString(item, "referenceType", notification.getReferenceType());
        addString(item, "referenceId", notification.getReferenceId());
        addInstant(item, "readAt", notification.getReadAt());
        return item;
    }

    private Notification toNotification(Map<String, AttributeValue> item) {
        Notification notification = new Notification();
        notification.setRecipientId(readString(item, "recipientId"));
        notification.setNotificationId(readString(item, "notificationId"));
        notification.setType(NotificationType.valueOf(readString(item, "type")));
        notification.setTitle(readString(item, "title"));
        notification.setMessage(readString(item, "message"));
        notification.setReferenceType(readString(item, "referenceType"));
        notification.setReferenceId(readString(item, "referenceId"));
        notification.setCreatedAt(Instant.parse(readString(item, "createdAt")));
        String readAt = readString(item, "readAt");
        notification.setReadAt(readAt == null ? null : Instant.parse(readAt));
        return notification;
    }

    private void addString(
            Map<String, AttributeValue> item,
            String name,
            String value) {
        if (value != null) {
            item.put(name, stringValue(value));
        }
    }

    private void addInstant(
            Map<String, AttributeValue> item,
            String name,
            Instant value) {
        if (value != null) {
            item.put(name, stringValue(value.toString()));
        }
    }

    private String readString(Map<String, AttributeValue> item, String name) {
        AttributeValue value = item.get(name);
        return value == null ? null : value.s();
    }

    private AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }
}
