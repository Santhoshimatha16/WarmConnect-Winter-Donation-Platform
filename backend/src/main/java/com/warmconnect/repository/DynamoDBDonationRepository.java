
package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    private AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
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
