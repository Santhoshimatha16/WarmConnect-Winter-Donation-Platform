package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
                        .item(donationItem("ASSIGNED", "volunteer-1"))
                        .build());

        Donation assigned = repository.assignDonation(
                "donation-1", "volunteer-1", "North").orElseThrow();

        assertEquals("ASSIGNED", assigned.getStatus());
        assertEquals("volunteer-1", assigned.getVolunteerId());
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
        assertEquals("volunteer-1",
                transaction.get(0).update().expressionAttributeValues()
                        .get(":volunteerId").s());
    }

    @Test
    void assignmentConflictDoesNotReturnSuccessOrReadBackDonation() {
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
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .getItem(any(GetItemRequest.class));
    }

    @Test
    void unexpectedTransactionCancellationIsNotConvertedToConflict() {
        TransactionCanceledException exception = TransactionCanceledException.builder()
                .message("validation error")
                .cancellationReasons(java.util.List.of(
                        CancellationReason.builder().code("ValidationError").build(),
                        CancellationReason.builder().code("None").build()))
                .build();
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

    private static Map<String, AttributeValue> donationItem(
            String status,
            String volunteerId) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("donationId", stringValue("donation-1"));
        item.put("donorName", stringValue("Donor"));
        item.put("itemType", stringValue("BLANKET"));
        item.put("quantity", numberValue("1"));
        item.put("pickupLocation", stringValue("North"));
        item.put("status", stringValue(status));
        if (volunteerId != null) {
            item.put("volunteerId", stringValue(volunteerId));
        }
        return item;
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue numberValue(String value) {
        return AttributeValue.builder().n(value).build();
    }
}
