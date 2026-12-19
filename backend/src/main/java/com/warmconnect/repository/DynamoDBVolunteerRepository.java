package com.warmconnect.repository;

import com.warmconnect.exception.VolunteerConflictException;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.VolunteerProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.Update;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
@Profile("!local")
public class DynamoDBVolunteerRepository implements VolunteerRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String donationsTableName;
    private final String volunteerTableName;
    private final String availabilityIndexName;
    private final String volunteerDonationsIndexName;

    public DynamoDBVolunteerRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.table-name}") String donationsTableName,
            @Value("${aws.dynamodb.volunteers-table-name:WarmConnectVolunteers}")
            String volunteerTableName,
            @Value("${aws.dynamodb.volunteers-availability-index-name:availability-index}")
            String availabilityIndexName,
            @Value("${aws.dynamodb.donations-volunteer-index-name:volunteerId-index}")
            String volunteerDonationsIndexName) {
        this.dynamoDbClient = dynamoDbClient;
        this.donationsTableName = donationsTableName;
        this.volunteerTableName = volunteerTableName;
        this.availabilityIndexName = availabilityIndexName;
        this.volunteerDonationsIndexName = volunteerDonationsIndexName;
    }

    @Override
    public VolunteerProfile createProfile(VolunteerProfile profile) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("volunteerId", stringValue(profile.getVolunteerId()));
        item.put("available", AttributeValue.builder().bool(profile.isAvailable()).build());
        item.put("availabilityStatus", stringValue(availabilityStatus(profile.isAvailable())));
        item.put("serviceAreas", listValue(profile.getServiceAreas()));
        item.put("maxActiveAssignments", numberValue(profile.getMaxActiveAssignments()));
        item.put("activeAssignments", numberValue(profile.getActiveAssignments()));
        item.put("createdAt", stringValue(Instant.now().toString()));
        try {
            dynamoDbClient.putItem(PutItemRequest.builder()
                    .tableName(volunteerTableName)
                    .item(item)
                    .conditionExpression("attribute_not_exists(#volunteerId)")
                    .expressionAttributeNames(Map.of("#volunteerId", "volunteerId"))
                    .build());
            return profile;
        } catch (ConditionalCheckFailedException exception) {
            throw new VolunteerConflictException("Volunteer profile already exists");
        }
    }

    @Override
    public Optional<VolunteerProfile> findProfile(String volunteerId) {
        return getProfileItem(volunteerId).map(this::toProfile);
    }

    @Override
    public Optional<VolunteerProfile> updateProfile(
            String volunteerId,
            boolean available,
            List<String> serviceAreas,
            int maxActiveAssignments) {
        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression("SET #available = :available, "
                        + "#availabilityStatus = :availabilityStatus, "
                        + "#serviceAreas = :serviceAreas, "
                        + "#maxAssignments = :maxAssignments")
                .conditionExpression("attribute_exists(#volunteerId) "
                        + "AND #activeAssignments <= :maxAssignments")
                .expressionAttributeNames(Map.of(
                        "#volunteerId", "volunteerId",
                        "#available", "available",
                        "#availabilityStatus", "availabilityStatus",
                        "#serviceAreas", "serviceAreas",
                        "#maxAssignments", "maxActiveAssignments",
                        "#activeAssignments", "activeAssignments"))
                .expressionAttributeValues(Map.of(
                        ":available", boolValue(available),
                        ":availabilityStatus", stringValue(availabilityStatus(available)),
                        ":serviceAreas", listValue(serviceAreas),
                        ":maxAssignments", numberValue(maxActiveAssignments)))
                .returnValues(software.amazon.awssdk.services.dynamodb.model.ReturnValue.ALL_NEW)
                .build();
        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(request);
            return Optional.of(toProfile(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            Optional<VolunteerProfile> current = findProfile(volunteerId);
            if (current.isEmpty()) {
                return Optional.empty();
            }
            throw new VolunteerConflictException(
                    "Maximum capacity cannot be less than active assignments");
        }
    }

    @Override
    public List<VolunteerProfile> findAllProfiles() {
        List<VolunteerProfile> profiles = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            ScanRequest.Builder builder = ScanRequest.builder().tableName(volunteerTableName);
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.scan(builder.build());
            response.items().stream().map(this::toProfile).forEach(profiles::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return profiles;
    }

    @Override
    public List<VolunteerProfile> findEligibleProfiles(String pickupLocation) {
        List<VolunteerProfile> eligible = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(volunteerTableName)
                    .indexName(availabilityIndexName)
                    .keyConditionExpression("#availabilityStatus = :available")
                    .expressionAttributeNames(Map.of("#availabilityStatus", "availabilityStatus"))
                    .expressionAttributeValues(Map.of(
                            ":available", stringValue("AVAILABLE")));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            response.items().stream()
                    .map(this::toProfile)
                    .filter(profile -> profile.getActiveAssignments()
                            < profile.getMaxActiveAssignments())
                    .filter(profile -> servesArea(profile, pickupLocation))
                    .forEach(eligible::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return eligible;
    }

    @Override
    public Optional<Donation> assignDonation(
            String donationId,
            String volunteerId,
            String pickupLocation) {
        String normalizedArea = normalizeArea(pickupLocation);
        Update donationUpdate = Update.builder()
                .tableName(donationsTableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #status = :assigned, #volunteerId = :volunteerId")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #status = :available AND #pickupLocation = :pickupLocation")
                .expressionAttributeNames(Map.of(
                        "#donationId", "donationId",
                        "#status", "status",
                        "#volunteerId", "volunteerId",
                        "#pickupLocation", "pickupLocation"))
                .expressionAttributeValues(Map.of(
                        ":assigned", stringValue(DonationStatus.ASSIGNED.name()),
                        ":available", stringValue(DonationStatus.AVAILABLE.name()),
                        ":volunteerId", stringValue(volunteerId),
                        ":pickupLocation", stringValue(pickupLocation)))
                .build();
        Update profileUpdate = Update.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression("ADD #activeAssignments :one")
                .conditionExpression("attribute_exists(#volunteerId) "
                        + "AND #available = :true "
                        + "AND #activeAssignments < #maxAssignments "
                        + "AND contains(#serviceAreas, :area)")
                .expressionAttributeNames(Map.of(
                        "#volunteerId", "volunteerId",
                        "#available", "available",
                        "#activeAssignments", "activeAssignments",
                        "#maxAssignments", "maxActiveAssignments",
                        "#serviceAreas", "serviceAreas"))
                .expressionAttributeValues(Map.of(
                        ":true", boolValue(true),
                        ":one", numberValue(1),
                        ":area", stringValue(normalizedArea)))
                .build();
        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(
                            TransactWriteItem.builder().update(donationUpdate).build(),
                            TransactWriteItem.builder().update(profileUpdate).build())
                    .build());
            return findDonation(donationId);
        } catch (TransactionCanceledException exception) {
            if (isExpectedConflict(exception)) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId) {
        if (!expectedStatus.canTransitionTo(targetStatus)
                || (clearVolunteerId
                && !(expectedStatus == DonationStatus.ASSIGNED
                && targetStatus == DonationStatus.AVAILABLE))) {
            return Optional.empty();
        }

        boolean releasesCapacity = releasesCapacity(expectedStatus, targetStatus);
        Map<String, String> names = new HashMap<>();
        names.put("#donationId", "donationId");
        names.put("#status", "status");
        names.put("#volunteerId", "volunteerId");
        Map<String, AttributeValue> values = new HashMap<>();
        values.put(":expectedStatus", stringValue(expectedStatus.name()));
        values.put(":targetStatus", stringValue(targetStatus.name()));
        values.put(":volunteerId", stringValue(volunteerId));

        String updateExpression = "SET #status = :targetStatus";
        if (clearVolunteerId) {
            updateExpression += " REMOVE #volunteerId";
        }
        String condition = "attribute_exists(#donationId) "
                + "AND #status = :expectedStatus AND #volunteerId = :volunteerId";
        if (targetStatus == DonationStatus.CANCELLED) {
            names.put("#beneficiaryRequestId", "beneficiaryRequestId");
            condition += " AND attribute_not_exists(#beneficiaryRequestId)";
        }
        Update donationUpdate = Update.builder()
                .tableName(donationsTableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression(updateExpression)
                .conditionExpression(condition)
                .expressionAttributeNames(names)
                .expressionAttributeValues(values)
                .build();

        if (!releasesCapacity) {
            try {
                dynamoDbClient.updateItem(UpdateItemRequest.builder()
                        .tableName(donationsTableName)
                        .key(Map.of("donationId", stringValue(donationId)))
                        .updateExpression(updateExpression)
                        .conditionExpression(condition)
                        .expressionAttributeNames(names)
                        .expressionAttributeValues(values)
                        .build());
                return findDonation(donationId);
            } catch (ConditionalCheckFailedException exception) {
                return Optional.empty();
            }
        }

        Update profileUpdate = Update.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression("ADD #activeAssignments :minusOne")
                .conditionExpression("attribute_exists(#volunteerId) "
                        + "AND #activeAssignments >= :one")
                .expressionAttributeNames(Map.of(
                        "#volunteerId", "volunteerId",
                        "#activeAssignments", "activeAssignments"))
                .expressionAttributeValues(Map.of(
                        ":minusOne", numberValue(-1),
                        ":one", numberValue(1)))
                .build();
        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(
                            TransactWriteItem.builder().update(donationUpdate).build(),
                            TransactWriteItem.builder().update(profileUpdate).build())
                    .build());
            return findDonation(donationId);
        } catch (TransactionCanceledException exception) {
            if (isExpectedConflict(exception)) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public List<Donation> findAssignedDonations(String volunteerId) {
        List<Donation> donations = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(donationsTableName)
                    .indexName(volunteerDonationsIndexName)
                    .keyConditionExpression("#volunteerId = :volunteerId")
                    .filterExpression("#status IN (:assigned, :pickedUp)")
                    .expressionAttributeNames(Map.of(
                            "#volunteerId", "volunteerId",
                            "#status", "status"))
                    .expressionAttributeValues(Map.of(
                            ":volunteerId", stringValue(volunteerId),
                            ":assigned", stringValue(DonationStatus.ASSIGNED.name()),
                            ":pickedUp", stringValue(DonationStatus.PICKED_UP.name())));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            response.items().stream().map(this::toDonation).forEach(donations::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return donations;
    }

    @Override
    public int countActiveAssignments(String volunteerId) {
        int count = 0;
        Map<String, AttributeValue> startKey = null;
        do {
            ScanRequest.Builder builder = ScanRequest.builder()
                    .tableName(donationsTableName)
                    .consistentRead(true)
                    .filterExpression(
                            "#volunteerId = :volunteerId "
                                    + "AND #status IN (:assigned, :pickedUp)")
                    .projectionExpression("#donationId")
                    .expressionAttributeNames(Map.of(
                            "#volunteerId", "volunteerId",
                            "#status", "status",
                            "#donationId", "donationId"))
                    .expressionAttributeValues(Map.of(
                            ":volunteerId", stringValue(volunteerId),
                            ":assigned", stringValue(DonationStatus.ASSIGNED.name()),
                            ":pickedUp", stringValue(DonationStatus.PICKED_UP.name())));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.scan(builder.build());
            count += response.items().size();
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return count;
    }

    private Optional<Map<String, AttributeValue>> getProfileItem(String volunteerId) {
        Map<String, AttributeValue> item = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .consistentRead(true)
                .build()).item();
        return item == null || item.isEmpty() ? Optional.empty() : Optional.of(item);
    }

    private Optional<Donation> findDonation(String donationId) {
        Map<String, AttributeValue> item = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(donationsTableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .consistentRead(true)
                .build()).item();
        return item == null || item.isEmpty() ? Optional.empty() : Optional.of(toDonation(item));
    }

    private VolunteerProfile toProfile(Map<String, AttributeValue> item) {
        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId(readString(item, "volunteerId"));
        AttributeValue available = item.get("available");
        profile.setAvailable(available != null && Boolean.TRUE.equals(available.bool()));
        AttributeValue serviceAreas = item.get("serviceAreas");
        profile.setServiceAreas(serviceAreas == null || serviceAreas.l() == null
                ? List.of()
                : serviceAreas.l().stream().map(AttributeValue::s).toList());
        profile.setMaxActiveAssignments(readNumber(item, "maxActiveAssignments"));
        profile.setActiveAssignments(readNumber(item, "activeAssignments"));
        return profile;
    }

    private Donation toDonation(Map<String, AttributeValue> item) {
        Donation donation = new Donation();
        donation.setDonationId(readString(item, "donationId"));
        donation.setDonorName(readString(item, "donorName"));
        donation.setItemType(readString(item, "itemType"));
        donation.setQuantity(readNumber(item, "quantity"));
        donation.setPickupLocation(readString(item, "pickupLocation"));
        donation.setVolunteerId(readString(item, "volunteerId"));
        donation.setStatus(readString(item, "status"));
        String createdAt = readString(item, "createdAt");
        donation.setCreatedAt(createdAt == null ? null : Instant.parse(createdAt));
        return donation;
    }

    private static boolean servesArea(VolunteerProfile profile, String pickupLocation) {
        String area = normalizeArea(pickupLocation);
        return profile.getServiceAreas().stream()
                .anyMatch(serviceArea -> normalizeArea(serviceArea).equals(area));
    }

    private static boolean releasesCapacity(
            DonationStatus expectedStatus,
            DonationStatus targetStatus) {
        return expectedStatus == DonationStatus.ASSIGNED
                && (targetStatus == DonationStatus.AVAILABLE
                || targetStatus == DonationStatus.CANCELLED)
                || expectedStatus == DonationStatus.PICKED_UP
                && targetStatus == DonationStatus.DISTRIBUTED;
    }

    private static boolean isExpectedConflict(TransactionCanceledException exception) {
        List<String> failureCodes = exception.cancellationReasons().stream()
                .map(reason -> reason.code())
                .filter(code -> code != null && !"None".equals(code))
                .toList();
        return !failureCodes.isEmpty()
                && failureCodes.stream().allMatch(code ->
                "ConditionalCheckFailed".equals(code)
                        || "TransactionConflict".equals(code));
    }

    private static String readString(Map<String, AttributeValue> item, String name) {
        AttributeValue value = item.get(name);
        return value == null ? null : value.s();
    }

    private static int readNumber(Map<String, AttributeValue> item, String name) {
        AttributeValue value = item.get(name);
        return value == null || value.n() == null ? 0 : Integer.parseInt(value.n());
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue numberValue(int value) {
        return AttributeValue.builder().n(Integer.toString(value)).build();
    }

    private static AttributeValue boolValue(boolean value) {
        return AttributeValue.builder().bool(value).build();
    }

    private static AttributeValue listValue(List<String> values) {
        return AttributeValue.builder()
                .l(values.stream().map(DynamoDBVolunteerRepository::stringValue).toList())
                .build();
    }

    private static String availabilityStatus(boolean available) {
        return available ? "AVAILABLE" : "UNAVAILABLE";
    }

    private static String normalizeArea(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
