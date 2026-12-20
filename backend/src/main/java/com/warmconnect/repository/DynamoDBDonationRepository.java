
package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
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
import java.util.Locale;

@Repository
@Profile("!local")
public class DynamoDBDonationRepository implements DonationRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String tableName;
    private final String donorIndexName;

    public DynamoDBDonationRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.table-name}") String tableName,
            @Value("${aws.dynamodb.donations-donor-index-name:donorId-index}")
                    String donorIndexName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
        this.donorIndexName = donorIndexName;
    }

    @Override
    public Donation save(Donation donation) {

        Map<String, AttributeValue> item = new HashMap<>();

        item.put("donationId", stringValue(donation.getDonationId()));
        if (donation.getDonorId() != null) {
            item.put("donorId", stringValue(donation.getDonorId()));
        }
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

        if (donation.getMatchedRequestId() != null) {
            item.put("beneficiaryRequestId", stringValue(donation.getMatchedRequestId()));
        }

        if (donation.getCreatedAt() != null) {
            item.put("createdAt", stringValue(donation.getCreatedAt().toString()));
        }
        if (donation.getPickupScheduledAt() != null) {
            item.put("pickupScheduledAt",
                    stringValue(donation.getPickupScheduledAt().toString()));
        }
        if (donation.getPickupScheduleStatus() != null) {
            item.put("pickupScheduleStatus",
                    stringValue(donation.getPickupScheduleStatus().name()));
        }
        if (donation.getImageKey() != null) {
            item.put("imageKey", stringValue(donation.getImageKey()));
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
    public Optional<Donation> attachImage(
            String donationId,
            String expectedDonorId,
            String imageKey) {
        Map<String, String> names = new HashMap<>();
        names.put("#donationId", "donationId");
        names.put("#imageKey", "imageKey");
        Map<String, AttributeValue> values = new HashMap<>();
        values.put(":imageKey", stringValue(imageKey));

        String condition = "attribute_exists(#donationId) AND attribute_not_exists(#imageKey)";
        if (expectedDonorId != null) {
            names.put("#donorId", "donorId");
            values.put(":donorId", stringValue(expectedDonorId));
            condition += " AND #donorId = :donorId";
        }

        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(tableName)
                    .key(Map.of("donationId", stringValue(donationId)))
                    .updateExpression("SET #imageKey = :imageKey")
                    .conditionExpression(condition)
                    .expressionAttributeNames(names)
                    .expressionAttributeValues(values)
                    .returnValues(ReturnValue.ALL_NEW)
                    .build());
            return Optional.of(toDonation(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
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
    public List<Donation> findByDonorId(String donorId) {
        List<Donation> donations = new ArrayList<>();
        Map<String, AttributeValue> lastEvaluatedKey = null;
        do {
            QueryRequest.Builder requestBuilder = QueryRequest.builder()
                    .tableName(tableName)
                    .indexName(donorIndexName)
                    .keyConditionExpression("#donorId = :donorId")
                    .expressionAttributeNames(Map.of("#donorId", "donorId"))
                    .expressionAttributeValues(Map.of(
                            ":donorId", stringValue(donorId)));
            if (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty()) {
                requestBuilder.exclusiveStartKey(lastEvaluatedKey);
            }
            var response = dynamoDbClient.query(requestBuilder.build());
            response.items().stream().map(this::toDonation).forEach(donations::add);
            lastEvaluatedKey = response.lastEvaluatedKey();
        } while (lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty());
        return donations;
    }

    @Override
    public Optional<Donation> updateDetails(
            String donationId,
            String expectedDonorId,
            String itemType,
            int quantity,
            String pickupLocation) {
        Map<String, String> attributeNames = new HashMap<>();
        attributeNames.put("#donationId", "donationId");
        attributeNames.put("#status", "status");
        attributeNames.put("#itemType", "itemType");
        attributeNames.put("#quantity", "quantity");
        attributeNames.put("#pickupLocation", "pickupLocation");
        attributeNames.put("#beneficiaryRequestId", "beneficiaryRequestId");

        Map<String, AttributeValue> attributeValues = new HashMap<>();
        attributeValues.put(":available", stringValue(DonationStatus.AVAILABLE.name()));
        attributeValues.put(":itemType", stringValue(itemType));
        attributeValues.put(":quantity", numberValue(quantity));
        attributeValues.put(":pickupLocation", stringValue(pickupLocation));

        String condition = "attribute_exists(#donationId) "
                + "AND #status = :available "
                + "AND attribute_not_exists(#beneficiaryRequestId)";
        if (expectedDonorId != null) {
            attributeNames.put("#donorId", "donorId");
            attributeValues.put(":donorId", stringValue(expectedDonorId));
            condition += " AND #donorId = :donorId";
        }

        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #itemType = :itemType, #quantity = :quantity, "
                        + "#pickupLocation = :pickupLocation")
                .conditionExpression(condition)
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
    public Optional<Donation> cancelAvailableDonation(String donationId, String donorId) {
        Map<String, String> attributeNames = Map.of(
                "#donationId", "donationId",
                "#donorId", "donorId",
                "#status", "status",
                "#beneficiaryRequestId", "beneficiaryRequestId");
        Map<String, AttributeValue> attributeValues = Map.of(
                ":donorId", stringValue(donorId),
                ":available", stringValue(DonationStatus.AVAILABLE.name()),
                ":cancelled", stringValue(DonationStatus.CANCELLED.name()));
        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #status = :cancelled")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #donorId = :donorId "
                        + "AND #status = :available "
                        + "AND attribute_not_exists(#beneficiaryRequestId)")
                .expressionAttributeNames(attributeNames)
                .expressionAttributeValues(attributeValues)
                .returnValues(ReturnValue.ALL_NEW)
                .build();
        try {
            return Optional.of(toDonation(dynamoDbClient.updateItem(request).attributes()));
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
        String condition = "attribute_exists(#donationId) AND #status = :expectedStatus";
        if (status == DonationStatus.CANCELLED) {
            attributeNames.put("#beneficiaryRequestId", "beneficiaryRequestId");
            condition += " AND attribute_not_exists(#beneficiaryRequestId)";
        }
        if (clearVolunteerId) {
            attributeNames.put("#volunteerId", "volunteerId");
            expression += " REMOVE #volunteerId";
        }

        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression(expression)
                .conditionExpression(condition)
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
    public List<Donation> findAvailableForRequest(
            String itemType,
            int minimumQuantity) {
        List<Donation> candidates = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            ScanRequest.Builder builder = ScanRequest.builder()
                    .tableName(tableName)
                    .filterExpression("#status = :available "
                            + "AND #itemType = :itemType "
                            + "AND #quantity >= :quantity "
                            + "AND attribute_not_exists(#beneficiaryRequestId)")
                    .expressionAttributeNames(Map.of(
                            "#status", "status",
                            "#itemType", "itemType",
                            "#quantity", "quantity",
                            "#beneficiaryRequestId", "beneficiaryRequestId"))
                    .expressionAttributeValues(Map.of(
                            ":available", stringValue(DonationStatus.AVAILABLE.name()),
                            ":itemType", stringValue(itemType.toUpperCase(Locale.ROOT)),
                            ":quantity", numberValue(minimumQuantity)));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.scan(builder.build());
            response.items().stream().map(this::toDonation).forEach(candidates::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return candidates;
    }

    @Override
    public Optional<Donation> reserveForRequest(
            String donationId,
            String requestId,
            String itemType,
            int minimumQuantity) {
        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #beneficiaryRequestId = :requestId")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #status = :available "
                        + "AND #itemType = :itemType "
                        + "AND #quantity >= :quantity "
                        + "AND attribute_not_exists(#beneficiaryRequestId)")
                .expressionAttributeNames(Map.of(
                        "#donationId", "donationId",
                        "#status", "status",
                        "#itemType", "itemType",
                        "#quantity", "quantity",
                        "#beneficiaryRequestId", "beneficiaryRequestId"))
                .expressionAttributeValues(Map.of(
                        ":available", stringValue(DonationStatus.AVAILABLE.name()),
                        ":itemType", stringValue(itemType.toUpperCase(Locale.ROOT)),
                        ":quantity", numberValue(minimumQuantity),
                        ":requestId", stringValue(requestId)))
                .returnValues(ReturnValue.ALL_NEW)
                .build();
        try {
            return Optional.of(toDonation(dynamoDbClient.updateItem(request).attributes()));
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
        donation.setDonorId(readString(item, "donorId"));
        donation.setDonorName(readString(item, "donorName"));
        donation.setItemType(readString(item, "itemType"));
        donation.setQuantity(Integer.parseInt(item.get("quantity").n()));
        donation.setPickupLocation(readString(item, "pickupLocation"));
        donation.setVolunteerId(readString(item, "volunteerId"));
        donation.setMatchedRequestId(readString(item, "beneficiaryRequestId"));
        donation.setStatus(readString(item, "status"));

        String createdAt = readString(item, "createdAt");
        if (createdAt != null) {
            donation.setCreatedAt(Instant.parse(createdAt));
        }
        String pickupScheduledAt = readString(item, "pickupScheduledAt");
        if (pickupScheduledAt != null) {
            donation.setPickupScheduledAt(Instant.parse(pickupScheduledAt));
        }
        String pickupScheduleStatus = readString(item, "pickupScheduleStatus");
        if (pickupScheduleStatus != null) {
            donation.setPickupScheduleStatus(
                    PickupScheduleStatus.valueOf(pickupScheduleStatus));
        }
        donation.setImageKey(readString(item, "imageKey"));

        return donation;
    }

    private String readString(
            Map<String, AttributeValue> item,
            String attributeName) {

        AttributeValue value = item.get(attributeName);

        return value == null ? null : value.s();
    }
}
