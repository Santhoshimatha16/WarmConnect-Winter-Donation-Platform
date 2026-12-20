package com.warmconnect.repository;

import com.warmconnect.exception.VolunteerConflictException;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.VolunteerProfile;
import com.warmconnect.util.LocationTextMatcher;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;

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
        String matchingArea = findProfile(volunteerId)
                .map(VolunteerProfile::getServiceAreas)
                .orElse(List.of())
                .stream()
                .filter(area -> LocationTextMatcher.matches(area, pickupLocation))
                .findFirst()
                .orElse(null);
        if (matchingArea == null) {
            return Optional.empty();
        }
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
                        ":area", stringValue(matchingArea)))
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
        return transitionDonation(
                donationId,
                volunteerId,
                expectedStatus,
                targetStatus,
                clearVolunteerId,
                null,
                null);
    }

    @Override
    public Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId,
            Instant expectedPickupScheduledAt,
            PickupScheduleStatus expectedPickupScheduleStatus) {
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
        String condition = "attribute_exists(#donationId) "
                + "AND #status = :expectedStatus AND #volunteerId = :volunteerId";
        if (clearVolunteerId) {
            updateExpression += " REMOVE #volunteerId";
        }
        boolean activeSchedule = expectedPickupScheduledAt != null
                && (expectedPickupScheduleStatus == PickupScheduleStatus.SCHEDULED
                || expectedPickupScheduleStatus == PickupScheduleStatus.IN_PROGRESS);
        boolean releasesPickupSlots = activeSchedule
                && (targetStatus == DonationStatus.PICKED_UP
                || targetStatus == DonationStatus.AVAILABLE
                || targetStatus == DonationStatus.CANCELLED);
        if (expectedPickupScheduledAt == null) {
            names.put("#pickupScheduledAt", "pickupScheduledAt");
            condition += " AND attribute_not_exists(#pickupScheduledAt)";
        } else {
            names.put("#pickupScheduledAt", "pickupScheduledAt");
            names.put("#pickupScheduleStatus", "pickupScheduleStatus");
            values.put(":expectedPickupAt", stringValue(expectedPickupScheduledAt.toString()));
            condition += " AND #pickupScheduledAt = :expectedPickupAt";
            if (expectedPickupScheduleStatus == null) {
                condition += " AND attribute_not_exists(#pickupScheduleStatus)";
            } else {
                values.put(
                        ":expectedPickupScheduleStatus",
                        stringValue(expectedPickupScheduleStatus.name()));
                condition += " AND #pickupScheduleStatus = :expectedPickupScheduleStatus";
            }
        }
        if (activeSchedule) {
            names.put("#pickupScheduleStatus", "pickupScheduleStatus");
            if (targetStatus == DonationStatus.PICKED_UP) {
                values.put(":completed", stringValue(PickupScheduleStatus.COMPLETED.name()));
                updateExpression += ", #pickupScheduleStatus = :completed";
            } else if (targetStatus == DonationStatus.AVAILABLE
                    || targetStatus == DonationStatus.CANCELLED) {
                values.put(":cancelled", stringValue(PickupScheduleStatus.CANCELLED.name()));
                updateExpression += ", #pickupScheduleStatus = :cancelled";
            }
        }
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

        if (!releasesCapacity && !releasesPickupSlots) {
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

        Map<String, String> profileNames = new HashMap<>();
        Map<String, AttributeValue> profileValues = new HashMap<>();
        String profileUpdateExpression = "";
        String profileCondition = "attribute_exists(#volunteerId)";
        profileNames.put("#volunteerId", "volunteerId");
        if (releasesCapacity) {
            profileNames.put("#activeAssignments", "activeAssignments");
            profileValues.put(":minusOne", numberValue(-1));
            profileValues.put(":one", numberValue(1));
            profileUpdateExpression = "ADD #activeAssignments :minusOne";
            profileCondition += " AND #activeAssignments >= :one";
        }
        if (releasesPickupSlots) {
            profileNames.put("#pickupScheduleSlots", "pickupScheduleSlots");
            profileValues.put(
                    ":pickupSlots",
                    stringSetValue(pickupSlotTokens(expectedPickupScheduledAt)));
            profileUpdateExpression += (profileUpdateExpression.isEmpty() ? "" : " ")
                    + "DELETE #pickupScheduleSlots :pickupSlots";
        }
        Update profileUpdate = Update.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression(profileUpdateExpression)
                .conditionExpression(profileCondition)
                .expressionAttributeNames(profileNames)
                .expressionAttributeValues(profileValues)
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
    public Optional<Donation> schedulePickup(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            String pickupLocation) {
        if (scheduledAt == null
                || scheduledAt.getEpochSecond() % 60 != 0
                || scheduledAt.getNano() != 0
                || pickupLocation == null || pickupLocation.isBlank()) {
            return Optional.empty();
        }
        Set<String> pickupSlots = pickupSlotTokens(scheduledAt);
        Map<String, String> profileNames = new HashMap<>();
        Map<String, AttributeValue> profileValues = new HashMap<>();
        profileNames.put("#volunteerId", "volunteerId");
        profileNames.put("#pickupScheduleSlots", "pickupScheduleSlots");
        StringJoiner slotConditions = new StringJoiner(" AND ");
        int index = 0;
        for (String slot : pickupSlots) {
            String placeholder = ":slot" + index++;
            profileValues.put(placeholder, stringValue(slot));
            slotConditions.add("NOT contains(#pickupScheduleSlots, " + placeholder + ")");
        }
        profileValues.put(":pickupSlots", stringSetValue(pickupSlots));
        Update profileUpdate = Update.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression("ADD #pickupScheduleSlots :pickupSlots")
                .conditionExpression("attribute_exists(#volunteerId) AND " + slotConditions)
                .expressionAttributeNames(profileNames)
                .expressionAttributeValues(profileValues)
                .build();

        Map<String, String> donationNames = Map.of(
                "#donationId", "donationId",
                "#status", "status",
                "#volunteerId", "volunteerId",
                "#pickupLocation", "pickupLocation",
                "#pickupScheduledAt", "pickupScheduledAt",
                "#pickupScheduleStatus", "pickupScheduleStatus");
        Map<String, AttributeValue> donationValues = Map.of(
                ":assigned", stringValue(DonationStatus.ASSIGNED.name()),
                ":volunteerId", stringValue(volunteerId),
                ":pickupLocation", stringValue(pickupLocation),
                ":scheduledAt", stringValue(scheduledAt.toString()),
                ":scheduled", stringValue(PickupScheduleStatus.SCHEDULED.name()),
                ":cancelled", stringValue(PickupScheduleStatus.CANCELLED.name()));
        Update donationUpdate = Update.builder()
                .tableName(donationsTableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #pickupScheduledAt = :scheduledAt, "
                        + "#pickupScheduleStatus = :scheduled")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #status = :assigned AND #volunteerId = :volunteerId "
                        + "AND #pickupLocation = :pickupLocation "
                        + "AND (attribute_not_exists(#pickupScheduledAt) "
                        + "OR #pickupScheduleStatus = :cancelled)")
                .expressionAttributeNames(donationNames)
                .expressionAttributeValues(donationValues)
                .build();
        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(
                            TransactWriteItem.builder().update(profileUpdate).build(),
                            TransactWriteItem.builder().update(donationUpdate).build())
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
    public Optional<Donation> transitionPickupSchedule(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            PickupScheduleStatus expectedStatus,
            PickupScheduleStatus targetStatus) {
        if (!isValidScheduleTransition(expectedStatus, targetStatus)) {
            return Optional.empty();
        }
        Map<String, String> names = new HashMap<>(Map.of(
                "#donationId", "donationId",
                "#status", "status",
                "#volunteerId", "volunteerId",
                "#pickupScheduledAt", "pickupScheduledAt",
                "#pickupScheduleStatus", "pickupScheduleStatus"));
        Map<String, AttributeValue> values = new HashMap<>(Map.of(
                ":assigned", stringValue(DonationStatus.ASSIGNED.name()),
                ":volunteerId", stringValue(volunteerId),
                ":scheduledAt", stringValue(scheduledAt.toString()),
                ":expectedScheduleStatus", stringValue(expectedStatus.name()),
                ":targetScheduleStatus", stringValue(targetStatus.name())));
        String updateExpression = "SET #pickupScheduleStatus = :targetScheduleStatus";
        if (targetStatus == PickupScheduleStatus.IN_PROGRESS) {
            try {
                dynamoDbClient.updateItem(UpdateItemRequest.builder()
                        .tableName(donationsTableName)
                        .key(Map.of("donationId", stringValue(donationId)))
                        .updateExpression(updateExpression)
                        .conditionExpression("attribute_exists(#donationId) "
                                + "AND #status = :assigned AND #volunteerId = :volunteerId "
                                + "AND #pickupScheduledAt = :scheduledAt "
                                + "AND #pickupScheduleStatus = :expectedScheduleStatus")
                        .expressionAttributeNames(names)
                        .expressionAttributeValues(values)
                        .build());
                return findDonation(donationId);
            } catch (ConditionalCheckFailedException exception) {
                return Optional.empty();
            }
        }

        values.put(":pickedUp", stringValue(DonationStatus.PICKED_UP.name()));
        Update donationUpdate = Update.builder()
                .tableName(donationsTableName)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #status = :pickedUp, "
                        + "#pickupScheduleStatus = :targetScheduleStatus")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #status = :assigned AND #volunteerId = :volunteerId "
                        + "AND #pickupScheduledAt = :scheduledAt "
                        + "AND #pickupScheduleStatus = :expectedScheduleStatus")
                .expressionAttributeNames(names)
                .expressionAttributeValues(values)
                .build();
        Update profileUpdate = Update.builder()
                .tableName(volunteerTableName)
                .key(Map.of("volunteerId", stringValue(volunteerId)))
                .updateExpression("DELETE #pickupScheduleSlots :pickupSlots")
                .conditionExpression("attribute_exists(#volunteerId)")
                .expressionAttributeNames(Map.of(
                        "#volunteerId", "volunteerId",
                        "#pickupScheduleSlots", "pickupScheduleSlots"))
                .expressionAttributeValues(Map.of(
                        ":pickupSlots", stringSetValue(pickupSlotTokens(scheduledAt))))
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
    public List<Donation> findDonationsByVolunteerId(String volunteerId) {
        List<Donation> donations = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(donationsTableName)
                    .indexName(volunteerDonationsIndexName)
                    .keyConditionExpression("#volunteerId = :volunteerId")
                    .expressionAttributeNames(Map.of("#volunteerId", "volunteerId"))
                    .expressionAttributeValues(Map.of(
                            ":volunteerId", stringValue(volunteerId)));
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
        donation.setDonorId(readString(item, "donorId"));
        donation.setDonorName(readString(item, "donorName"));
        donation.setItemType(readString(item, "itemType"));
        donation.setQuantity(readNumber(item, "quantity"));
        donation.setPickupLocation(readString(item, "pickupLocation"));
        donation.setVolunteerId(readString(item, "volunteerId"));
        donation.setMatchedRequestId(readString(item, "beneficiaryRequestId"));
        donation.setImageKey(readString(item, "imageKey"));
        donation.setStatus(readString(item, "status"));
        String createdAt = readString(item, "createdAt");
        donation.setCreatedAt(createdAt == null ? null : Instant.parse(createdAt));
        String pickupScheduledAt = readString(item, "pickupScheduledAt");
        donation.setPickupScheduledAt(
                pickupScheduledAt == null ? null : Instant.parse(pickupScheduledAt));
        String pickupScheduleStatus = readString(item, "pickupScheduleStatus");
        donation.setPickupScheduleStatus(pickupScheduleStatus == null
                ? null
                : PickupScheduleStatus.valueOf(pickupScheduleStatus));
        return donation;
    }

    private static boolean servesArea(VolunteerProfile profile, String pickupLocation) {
        return LocationTextMatcher.servesArea(profile.getServiceAreas(), pickupLocation);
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

    private static boolean isValidScheduleTransition(
            PickupScheduleStatus expectedStatus,
            PickupScheduleStatus targetStatus) {
        return expectedStatus == PickupScheduleStatus.SCHEDULED
                        && targetStatus == PickupScheduleStatus.IN_PROGRESS
                || expectedStatus == PickupScheduleStatus.IN_PROGRESS
                        && targetStatus == PickupScheduleStatus.COMPLETED;
    }

    private static Set<String> pickupSlotTokens(Instant scheduledAt) {
        if (scheduledAt == null
                || scheduledAt.getEpochSecond() % 60 != 0
                || scheduledAt.getNano() != 0) {
            throw new IllegalArgumentException("Pickup schedule must align to a whole minute");
        }
        Set<String> slots = new LinkedHashSet<>();
        long startMinute = scheduledAt.getEpochSecond() / 60;
        for (int minute = 0; minute < 60; minute++) {
            slots.add(Long.toString(startMinute + minute));
        }
        return slots;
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

    private static AttributeValue stringSetValue(Set<String> values) {
        return AttributeValue.builder().ss(values).build();
    }

    private static String availabilityStatus(boolean available) {
        return available ? "AVAILABLE" : "UNAVAILABLE";
    }

}
