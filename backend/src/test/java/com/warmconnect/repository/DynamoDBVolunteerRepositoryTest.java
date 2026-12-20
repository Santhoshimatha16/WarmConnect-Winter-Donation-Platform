package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDBVolunteerRepositoryTest {

    private DynamoDbClient dynamoDbClient;
    private DynamoDBVolunteerRepository repository;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        repository = new DynamoDBVolunteerRepository(
                dynamoDbClient,
                "WarmConnectDonations",
                "WarmConnectVolunteers",
                "availability-index",
                "volunteerId-index");
    }

    @Test
    void assignmentUsesAtomicDonationAndCapacityConditions() {
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(TransactWriteItemsResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(profileItem("volunteer-1", List.of("north shore")))
                        .build())
                .thenReturn(GetItemResponse.builder()
                        .item(donationItem("ASSIGNED", "volunteer-1"))
                        .build());

        Donation assigned = repository.assignDonation(
                "donation-1", "volunteer-1", "42 Main Road, NORTH-SHORE").orElseThrow();

        assertEquals("ASSIGNED", assigned.getStatus());
        assertEquals("volunteer-1", assigned.getVolunteerId());
        assertEquals("donor-1", assigned.getDonorId());
        ArgumentCaptor<TransactWriteItemsRequest> captor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(dynamoDbClient).transactWriteItems(captor.capture());
        var transaction = captor.getValue().transactItems();
        assertEquals(2, transaction.size());
        assertEquals("WarmConnectDonations", transaction.get(0).update().tableName());
        assertTrue(transaction.get(0).update().conditionExpression()
                .contains("#status = :available"));
        assertEquals("WarmConnectVolunteers", transaction.get(1).update().tableName());
        assertTrue(transaction.get(1).update().conditionExpression()
                .contains("#activeAssignments < #maxAssignments"));
        assertTrue(transaction.get(1).update().conditionExpression()
                .contains("contains(#serviceAreas, :area)"));
        assertEquals("north shore",
                transaction.get(1).update().expressionAttributeValues().get(":area").s());
        assertEquals("volunteer-1",
                transaction.get(0).update().expressionAttributeValues()
                        .get(":volunteerId").s());
    }

    @Test
    void assignmentConflictDoesNotReturnSuccessOrReadBackDonation() {
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(profileItem("volunteer-1", List.of("north")))
                        .build());
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder()
                        .message("conditional check failed")
                        .cancellationReasons(java.util.List.of(
                                CancellationReason.builder()
                                        .code("ConditionalCheckFailed")
                                        .build(),
                                CancellationReason.builder().code("None").build()))
                        .build());

        Optional<Donation> result = repository.assignDonation(
                "donation-1", "volunteer-1", "North");

        assertTrue(result.isEmpty());
        verify(dynamoDbClient).getItem(any(GetItemRequest.class));
    }

    @Test
    void assignmentDoesNotWriteWhenNoServiceAreaMatchesLocationText() {
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(profileItem("volunteer-1", List.of("south")))
                        .build());

        Optional<Donation> result = repository.assignDonation(
                "donation-1", "volunteer-1", "42 Main Road, North Shore");

        assertTrue(result.isEmpty());
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .transactWriteItems(any(TransactWriteItemsRequest.class));
    }

    @Test
    void eligibleDiscoveryFiltersProfilesByNormalizedAreaPhrase() {
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder()
                        .items(List.of(
                                profileItem("volunteer-1", List.of("north shore")),
                                profileItem("volunteer-2", List.of("york"))))
                        .build());

        List<com.warmconnect.model.VolunteerProfile> eligible =
                repository.findEligibleProfiles("42 Main Road, NORTH-SHORE");

        assertEquals(List.of("volunteer-1"),
                eligible.stream()
                        .map(com.warmconnect.model.VolunteerProfile::getVolunteerId)
                        .toList());
    }

    @Test
    void unexpectedTransactionCancellationIsNotConvertedToConflict() {
        TransactionCanceledException exception = TransactionCanceledException.builder()
                .message("validation error")
                .cancellationReasons(java.util.List.of(
                        CancellationReason.builder().code("ValidationError").build(),
                        CancellationReason.builder().code("None").build()))
                .build();
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(profileItem("volunteer-1", List.of("north")))
                        .build());
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(exception);

        TransactionCanceledException actual = org.junit.jupiter.api.Assertions.assertThrows(
                TransactionCanceledException.class,
                () -> repository.assignDonation("donation-1", "volunteer-1", "North"));

        assertEquals(exception, actual);
    }

    @Test
    void releaseTransitionAtomicallyDecrementsCapacity() {
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(TransactWriteItemsResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(donationItem("AVAILABLE", null))
                        .build());

        Optional<Donation> result = repository.transitionDonation(
                "donation-1",
                "volunteer-1",
                DonationStatus.ASSIGNED,
                DonationStatus.AVAILABLE,
                true);

        assertTrue(result.isPresent());
        ArgumentCaptor<TransactWriteItemsRequest> captor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(dynamoDbClient).transactWriteItems(captor.capture());
        assertEquals(2, captor.getValue().transactItems().size());
        assertTrue(captor.getValue().transactItems().get(1).update()
                .updateExpression().contains("ADD #activeAssignments :minusOne"));
        assertTrue(captor.getValue().transactItems().get(0).update()
                .updateExpression().contains("REMOVE #volunteerId"));
    }

    @Test
    void initialCapacityCountUsesStrongConsistentPaginatedTableScan() {
        Map<String, AttributeValue> firstPageKey =
                Map.of("donationId", stringValue("donation-1"));
        when(dynamoDbClient.scan(any(ScanRequest.class)))
                .thenReturn(ScanResponse.builder()
                        .items(List.of(Map.of(
                                "donationId", stringValue("donation-1"))))
                        .lastEvaluatedKey(firstPageKey)
                        .build())
                .thenReturn(ScanResponse.builder()
                        .items(List.of(Map.of(
                                "donationId", stringValue("donation-2"))))
                        .build());

        int count = repository.countActiveAssignments("volunteer-1");

        assertEquals(2, count);
        ArgumentCaptor<ScanRequest> captor = ArgumentCaptor.forClass(ScanRequest.class);
        verify(dynamoDbClient, org.mockito.Mockito.times(2)).scan(captor.capture());
        ScanRequest firstRequest = captor.getAllValues().get(0);
        ScanRequest secondRequest = captor.getAllValues().get(1);
        assertTrue(firstRequest.consistentRead());
        assertEquals("WarmConnectDonations", firstRequest.tableName());
        assertTrue(firstRequest.filterExpression().contains("#volunteerId = :volunteerId"));
        assertTrue(firstRequest.filterExpression().contains("#status IN"));
        assertEquals(firstPageKey, secondRequest.exclusiveStartKey());
    }

    @Test
    void volunteerStatisticsQueryIncludesCompletedDonationHistoryFromExistingIndex() {
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder()
                        .items(List.of(
                                donationItem("ASSIGNED", "volunteer-1"),
                                donationItem("DISTRIBUTED", "volunteer-1")))
                        .build());

        List<Donation> donations = repository.findDonationsByVolunteerId("volunteer-1");

        assertEquals(2, donations.size());
        assertEquals("DISTRIBUTED", donations.get(1).getStatus());
        ArgumentCaptor<QueryRequest> captor = ArgumentCaptor.forClass(QueryRequest.class);
        verify(dynamoDbClient).query(captor.capture());
        QueryRequest request = captor.getValue();
        assertEquals("WarmConnectDonations", request.tableName());
        assertEquals("volunteerId-index", request.indexName());
        assertEquals("#volunteerId = :volunteerId", request.keyConditionExpression());
        assertTrue(request.filterExpression() == null);
        assertEquals("volunteer-1", request.expressionAttributeValues()
                .get(":volunteerId").s());
    }

    @Test
    void invalidTransitionIsRejectedWithoutDynamoDbWrite() {
        Optional<Donation> result = repository.transitionDonation(
                "donation-1",
                "volunteer-1",
                DonationStatus.AVAILABLE,
                DonationStatus.PICKED_UP,
                false);

        assertFalse(result.isPresent());
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .transactWriteItems(any(TransactWriteItemsRequest.class));
    }

    @Test
    void pickupSchedulingAtomicallyReservesAllSixtyVolunteerSlots() {
        Instant scheduledAt = Instant.parse("2030-01-01T10:00:00Z");
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(TransactWriteItemsResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(donationItem(
                                "ASSIGNED",
                                "volunteer-1",
                                scheduledAt,
                                PickupScheduleStatus.SCHEDULED))
                        .build());

        Donation scheduled = repository.schedulePickup(
                "donation-1", "volunteer-1", scheduledAt, "North").orElseThrow();

        assertEquals(scheduledAt, scheduled.getPickupScheduledAt());
        assertEquals(PickupScheduleStatus.SCHEDULED, scheduled.getPickupScheduleStatus());
        ArgumentCaptor<TransactWriteItemsRequest> captor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(dynamoDbClient).transactWriteItems(captor.capture());
        var updates = captor.getValue().transactItems();
        assertEquals(2, updates.size());
        assertEquals("WarmConnectVolunteers", updates.get(0).update().tableName());
        assertEquals(60, updates.get(0).update().expressionAttributeValues()
                .get(":pickupSlots").ss().size());
        assertTrue(updates.get(0).update().conditionExpression()
                .contains("NOT contains(#pickupScheduleSlots"));
        assertEquals("WarmConnectDonations", updates.get(1).update().tableName());
        assertTrue(updates.get(1).update().conditionExpression()
                .contains("#volunteerId = :volunteerId"));
    }

    @Test
    void pickupScheduleCollisionIsReturnedAsAnExpectedConflict() {
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder()
                        .message("pickup slot already reserved")
                        .cancellationReasons(List.of(
                                CancellationReason.builder()
                                        .code("ConditionalCheckFailed")
                                        .build(),
                                CancellationReason.builder().code("None").build()))
                        .build());

        Optional<Donation> result = repository.schedulePickup(
                "donation-1",
                "volunteer-1",
                Instant.parse("2030-01-01T10:00:00Z"),
                "North");

        assertTrue(result.isEmpty());
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .getItem(any(GetItemRequest.class));
    }

    @Test
    void completingPickupUpdatesDonationAndReleasesReservedSlotsAtomically() {
        Instant scheduledAt = Instant.parse("2030-01-01T10:00:00Z");
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(TransactWriteItemsResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(donationItem(
                                "PICKED_UP",
                                "volunteer-1",
                                scheduledAt,
                                PickupScheduleStatus.COMPLETED))
                        .build());

        Donation completed = repository.transitionPickupSchedule(
                "donation-1",
                "volunteer-1",
                scheduledAt,
                PickupScheduleStatus.IN_PROGRESS,
                PickupScheduleStatus.COMPLETED).orElseThrow();

        assertEquals(DonationStatus.PICKED_UP.name(), completed.getStatus());
        ArgumentCaptor<TransactWriteItemsRequest> captor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(dynamoDbClient).transactWriteItems(captor.capture());
        var updates = captor.getValue().transactItems();
        assertEquals(2, updates.size());
        assertTrue(updates.get(0).update().updateExpression()
                .contains("#status = :pickedUp"));
        assertTrue(updates.get(1).update().updateExpression()
                .contains("DELETE #pickupScheduleSlots :pickupSlots"));
    }

    @Test
    void transitionDonationPreservesMatchedRequestAndImageKeyFromDynamoDbItem() {
        Map<String, AttributeValue> distributedItem = donationItem("DISTRIBUTED", "volunteer-1");
        distributedItem.put("beneficiaryRequestId", stringValue("request-99"));
        distributedItem.put("imageKey", stringValue("donations/server-generated.png"));
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(TransactWriteItemsResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(distributedItem).build());

        Donation distributed = repository.transitionDonation(
                "donation-1",
                "volunteer-1",
                DonationStatus.PICKED_UP,
                DonationStatus.DISTRIBUTED,
                false,
                null,
                null).orElseThrow();

        assertEquals("request-99", distributed.getMatchedRequestId());
        assertEquals("donations/server-generated.png", distributed.getImageKey());
        assertTrue(distributed.isImageAvailable());
    }

    private static Map<String, AttributeValue> donationItem(
            String status,
            String volunteerId) {
        return donationItem(status, volunteerId, null, null);
    }

    private static Map<String, AttributeValue> donationItem(
            String status,
            String volunteerId,
            Instant scheduledAt,
            PickupScheduleStatus scheduleStatus) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("donationId", stringValue("donation-1"));
        item.put("donorId", stringValue("donor-1"));
        item.put("donorName", stringValue("Donor"));
        item.put("itemType", stringValue("BLANKET"));
        item.put("quantity", numberValue("1"));
        item.put("pickupLocation", stringValue("North"));
        item.put("status", stringValue(status));
        if (volunteerId != null) {
            item.put("volunteerId", stringValue(volunteerId));
        }
        if (scheduledAt != null) {
            item.put("pickupScheduledAt", stringValue(scheduledAt.toString()));
        }
        if (scheduleStatus != null) {
            item.put("pickupScheduleStatus", stringValue(scheduleStatus.name()));
        }
        return item;
    }

    private static Map<String, AttributeValue> profileItem(
            String volunteerId,
            List<String> serviceAreas) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("volunteerId", stringValue(volunteerId));
        item.put("available", AttributeValue.builder().bool(true).build());
        item.put("availabilityStatus", stringValue("AVAILABLE"));
        item.put("serviceAreas", AttributeValue.builder()
                .l(serviceAreas.stream().map(DynamoDBVolunteerRepositoryTest::stringValue).toList())
                .build());
        item.put("maxActiveAssignments", numberValue("5"));
        item.put("activeAssignments", numberValue("0"));
        return item;
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue numberValue(String value) {
        return AttributeValue.builder().n(value).build();
    }
}
