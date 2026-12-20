package com.warmconnect.repository;

import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDBNotificationRepositoryTest {

    private static final String TABLE_NAME = "WarmConnectNotifications";

    private DynamoDbClient client;
    private DynamoDBNotificationRepository repository;

    @BeforeEach
    void setUp() {
        client = mock(DynamoDbClient.class);
        repository = new DynamoDBNotificationRepository(client, TABLE_NAME);
    }

    @Test
    void createUsesRecipientAndNotificationKeysWithConditionalPut() {
        repository.createIfAbsent(notification());

        ArgumentCaptor<PutItemRequest> captor = ArgumentCaptor.forClass(PutItemRequest.class);
        verify(client).putItem(captor.capture());
        PutItemRequest request = captor.getValue();
        assertEquals(TABLE_NAME, request.tableName());
        assertEquals("donor-1", request.item().get("recipientId").s());
        assertEquals("notification-1", request.item().get("notificationId").s());
        assertTrue(request.conditionExpression().contains("attribute_not_exists"));
    }

    @Test
    void listQueriesOnlyTheRecipientPartition() {
        when(client.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder()
                        .items(List.of(notificationItem()))
                        .build());

        Notification result = repository.findByRecipientId("donor-1").get(0);

        assertEquals("notification-1", result.getNotificationId());
        assertEquals(NotificationType.DONATION_CREATED, result.getType());
        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(client).query(captor.capture());
        assertEquals("donor-1", captor.getValue()
                .expressionAttributeValues().get(":recipientId").s());
        assertTrue(captor.getValue().consistentRead());
    }

    @Test
    void markReadUsesBothOwnershipKeysAndConditionalReadState() {
        Map<String, AttributeValue> updated = new HashMap<>(notificationItem());
        updated.put("readAt", stringValue("2026-01-01T12:00:00Z"));
        when(client.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updated).build());

        Notification result = repository.markRead(
                "donor-1", "notification-1", Instant.parse("2026-01-01T12:00:00Z"))
                .orElseThrow();

        assertEquals(Instant.parse("2026-01-01T12:00:00Z"), result.getReadAt());
        ArgumentCaptor<UpdateItemRequest> captor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(captor.capture());
        UpdateItemRequest request = captor.getValue();
        assertEquals("donor-1", request.key().get("recipientId").s());
        assertEquals("notification-1", request.key().get("notificationId").s());
        assertTrue(request.conditionExpression().contains("attribute_not_exists(#readAt)"));
    }

    @Test
    void unreadCountQueriesRecipientPartitionWithReadFilter() {
        when(client.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder().count(3).build());

        assertEquals(3, repository.countUnread("donor-1"));

        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(client).query(captor.capture());
        assertEquals("attribute_not_exists(#readAt)", captor.getValue().filterExpression());
        assertEquals("donor-1", captor.getValue()
                .expressionAttributeValues().get(":recipientId").s());
    }

    private static Notification notification() {
        Notification notification = new Notification();
        notification.setNotificationId("notification-1");
        notification.setRecipientId("donor-1");
        notification.setType(NotificationType.DONATION_CREATED);
        notification.setTitle("Donation created");
        notification.setMessage("Your donation was created.");
        notification.setCreatedAt(Instant.parse("2026-01-01T11:00:00Z"));
        return notification;
    }

    private static Map<String, AttributeValue> notificationItem() {
        return Map.of(
                "recipientId", stringValue("donor-1"),
                "notificationId", stringValue("notification-1"),
                "type", stringValue("DONATION_CREATED"),
                "title", stringValue("Donation created"),
                "message", stringValue("Your donation was created."),
                "createdAt", stringValue("2026-01-01T11:00:00Z"));
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }
}
