
package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

@Repository
@Profile("!local")
public class DynamoDBDonationRepository implements DonationRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String tableName;

    public DynamoDBDonationRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.table-name}") String tableName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
    }

    @Override
    public Donation save(Donation donation) {

        Map<String, AttributeValue> item = new HashMap<>();

        item.put("donationId", stringValue(donation.getDonationId()));
        item.put("donorName", stringValue(donation.getDonorName()));
        item.put("itemType", stringValue(donation.getItemType()));
        item.put("quantity", AttributeValue.builder()
                .n(String.valueOf(donation.getQuantity()))
                .build());
        item.put("pickupLocation", stringValue(donation.getPickupLocation()));
        item.put("status", stringValue(donation.getStatus()));

        if (donation.getVolunteerId() != null) {
            item.put("volunteerId", stringValue(donation.getVolunteerId()));
        }

        if (donation.getCreatedAt() != null) {
            item.put("createdAt", stringValue(donation.getCreatedAt().toString()));
        }

        PutItemRequest request = PutItemRequest.builder()
                .tableName(tableName)
                .item(item)
                .build();

        dynamoDbClient.putItem(request);

        return donation;
    }

    @Override
    public Optional<Donation> findById(String donationId) {

        GetItemRequest request = GetItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .consistentRead(true)
                .build();

        Map<String, AttributeValue> item =
                dynamoDbClient.getItem(request).item();

        if (item == null || item.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(toDonation(item));
    }

    @Override
    public List<Donation> findAll() {

        List<Donation> donations = new ArrayList<>();
        Map<String, AttributeValue> lastEvaluatedKey = null;

        do {
            ScanRequest.Builder requestBuilder = ScanRequest.builder()
                    .tableName(tableName);

            if (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty()) {
                requestBuilder.exclusiveStartKey(lastEvaluatedKey);
            }

            var response = dynamoDbClient.scan(requestBuilder.build());

            for (Map<String, AttributeValue> item : response.items()) {
                donations.add(toDonation(item));
            }

            lastEvaluatedKey = response.lastEvaluatedKey();

        } while (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty());

        return donations;
    }

    @Override
    public Optional<Donation> updateDetails(
            String donationId,
            String donorName,
            String itemType,
            int quantity,
            String pickupLocation) {
        Map<String, String> attributeNames = new HashMap<>();
        attributeNames.put("#donationId", "donationId");
        attributeNames.put("#donorName", "donorName");
        attributeNames.put("#itemType", "itemType");
        attributeNames.put("#quantity", "quantity");
        attributeNames.put("#pickupLocation", "pickupLocation");

        Map<String, AttributeValue> attributeValues = new HashMap<>();
        attributeValues.put(":donorName", stringValue(donorName));
        attributeValues.put(":itemType", stringValue(itemType));
        attributeValues.put(":quantity", numberValue(quantity));
        attributeValues.put(":pickupLocation", stringValue(pickupLocation));

        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #donorName = :donorName, "
                        + "#itemType = :itemType, #quantity = :quantity, "
                        + "#pickupLocation = :pickupLocation")
                .conditionExpression("attribute_exists(#donationId)")
                .expressionAttributeNames(attributeNames)
                .expressionAttributeValues(attributeValues)
                .returnValues(ReturnValue.ALL_NEW)
                .build();

        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(request);
            return Optional.of(toDonation(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Donation> updateStatus(
            String donationId,
            DonationStatus expectedStatus,
            DonationStatus status,
            String volunteerId,
            boolean clearVolunteerId) {
        if (!expectedStatus.canTransitionTo(status, volunteerId, clearVolunteerId)) {
            return Optional.empty();
        }

        Map<String, String> attributeNames = new HashMap<>();
        attributeNames.put("#donationId", "donationId");
        attributeNames.put("#status", "status");

        Map<String, AttributeValue> attributeValues = new HashMap<>();
        attributeValues.put(":expectedStatus", stringValue(expectedStatus.name()));
        attributeValues.put(":status", stringValue(status.name()));

        StringJoiner updateExpression = new StringJoiner(", ", "SET ", "");
        updateExpression.add("#status = :status");
        if (volunteerId != null) {
            attributeNames.put("#volunteerId", "volunteerId");
            attributeValues.put(":volunteerId", stringValue(volunteerId));
            updateExpression.add("#volunteerId = :volunteerId");
        }

        String expression = updateExpression.toString();
        if (clearVolunteerId) {
            attributeNames.put("#volunteerId", "volunteerId");
            expression += " REMOVE #volunteerId";
        }

        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression(expression)
                .conditionExpression(
                        "attribute_exists(#donationId) AND #status = :expectedStatus")
                .expressionAttributeNames(attributeNames)
                .expressionAttributeValues(attributeValues)
                .returnValues(ReturnValue.ALL_NEW)
                .build();

        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(request);
            return Optional.of(toDonation(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    private AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private AttributeValue numberValue(int value) {
        return AttributeValue.builder().n(String.valueOf(value)).build();
    }

    private Donation toDonation(Map<String, AttributeValue> item) {

        Donation donation = new Donation();

        donation.setDonationId(readString(item, "donationId"));
        donation.setDonorName(readString(item, "donorName"));
        donation.setItemType(readString(item, "itemType"));
        donation.setQuantity(Integer.parseInt(item.get("quantity").n()));
        donation.setPickupLocation(readString(item, "pickupLocation"));
        donation.setVolunteerId(readString(item, "volunteerId"));
        donation.setStatus(readString(item, "status"));

        String createdAt = readString(item, "createdAt");
        if (createdAt != null) {
            donation.setCreatedAt(Instant.parse(createdAt));
        }

        return donation;
    }

    private String readString(
            Map<String, AttributeValue> item,
            String attributeName) {

        AttributeValue value = item.get(attributeName);

        return value == null ? null : value.s();
    }
}
