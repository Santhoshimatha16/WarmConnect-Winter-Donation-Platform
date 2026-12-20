package com.warmconnect.repository;

import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.RequestUrgency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.CancellationReason;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDBBeneficiaryRequestRepositoryTest {

    private DynamoDbClient client;
    private DynamoDBBeneficiaryRequestRepository repository;

    @BeforeEach
    void setUp() {
        client = mock(DynamoDbClient.class);
        repository = new DynamoDBBeneficiaryRequestRepository(
                client,
                "WarmConnectBeneficiaryRequests",
                "WarmConnectDonations",
                "beneficiaryId-index",
                "status-index");
    }

    @Test
    void saveUsesRequestIdAsPartitionKeyAndGuardsAgainstOverwrite() {
        var request = new com.warmconnect.model.BeneficiaryRequest();
        request.setRequestId("request-1");
        request.setBeneficiaryId("beneficiary-1");
        request.setItemType("BLANKET");
        request.setQuantity(2);
        request.setDeliveryLocation("North");
        request.setUrgency(RequestUrgency.HIGH);
        request.setStatus(BeneficiaryRequestStatus.PENDING);
        request.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        request.setUpdatedAt(request.getCreatedAt());

        repository.save(request);

        ArgumentCaptor<PutItemRequest> captor = ArgumentCaptor.forClass(PutItemRequest.class);
        verify(client).putItem(captor.capture());
        assertEquals("WarmConnectBeneficiaryRequests", captor.getValue().tableName());
        assertEquals("request-1", captor.getValue().item().get("requestId").s());
        assertEquals("beneficiary-1", captor.getValue().item().get("beneficiaryId").s());
        assertEquals("PENDING", captor.getValue().item().get("status").s());
        assertTrue(captor.getValue().conditionExpression().contains("attribute_not_exists"));
    }

    @Test
    void reviewUsesConditionalPendingStateAndActualRequestKey() {
        when(client.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse
                        .builder()
                        .attributes(requestItem("request-2", "APPROVED"))
                        .build());

        repository.approve("request-2", "admin-2", Instant.now());

        ArgumentCaptor<UpdateItemRequest> captor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(captor.capture());
        assertEquals("request-2", captor.getValue().key().get("requestId").s());
        assertEquals("PENDING", captor.getValue().expressionAttributeValues()
                .get(":pending").s());
        assertTrue(captor.getValue().conditionExpression().contains("#status = :pending"));
    }

    @Test
    void attachImageRequiresTheBeneficiaryOwnerAndStoresAnObjectKey() {
        Map<String, AttributeValue> updated = new HashMap<>(
                requestItem("request-image", "PENDING"));
        updated.put("imageKey", stringValue("beneficiary-requests/server-generated.png"));
        when(client.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse
                        .builder()
                        .attributes(updated)
                        .build());

        var result = repository.attachImage(
                "request-image",
                "beneficiary-1",
                "beneficiary-requests/server-generated.png").orElseThrow();

        assertEquals("beneficiary-requests/server-generated.png", result.getImageKey());
        var captor = ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(client).updateItem(captor.capture());
        assertTrue(captor.getValue().conditionExpression()
                .contains("#beneficiaryId = :beneficiaryId"));
        assertTrue(captor.getValue().conditionExpression()
                .contains("attribute_not_exists(#imageKey)"));
    }

    @Test
    void matchingAtomicallyConditionsBothDonationAndApprovedRequest() {
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenReturn(software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsResponse
                        .builder().build());
        when(client.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(requestItem("request-3", "APPROVED"))
                        .build());

        Optional<com.warmconnect.model.BeneficiaryRequest> result =
                repository.matchDonation(
                        "request-3",
                        "donation-3",
                        "BLANKET",
                        2,
                        Instant.now());

        assertTrue(result.isPresent());
        ArgumentCaptor<TransactWriteItemsRequest> captor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(client).transactWriteItems(captor.capture());
        var updates = captor.getValue().transactItems();
        assertEquals(2, updates.size());
        assertEquals("WarmConnectDonations", updates.get(0).update().tableName());
        assertTrue(updates.get(0).update().conditionExpression()
                .contains("attribute_not_exists(#beneficiaryRequestId)"));
        assertEquals("WarmConnectBeneficiaryRequests", updates.get(1).update().tableName());
        assertTrue(updates.get(1).update().conditionExpression()
                .contains("#status = :approved"));
        assertTrue(updates.get(1).update().conditionExpression()
                .contains("attribute_not_exists(#matchedDonationId)"));
    }

    @Test
    void conditionalTransactionCancellationIsReportedAsConflictResult() {
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder()
                        .cancellationReasons(CancellationReason.builder()
                                .code("ConditionalCheckFailed")
                                .build())
                        .build());

        Optional<com.warmconnect.model.BeneficiaryRequest> result =
                repository.matchDonation(
                        "request-4",
                        "donation-4",
                        "BLANKET",
                        2,
                        Instant.now());

        assertTrue(result.isEmpty());
    }

    @Test
    void transactionConflictCancellationIsReportedAsConflictResult() {
        when(client.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder()
                        .cancellationReasons(CancellationReason.builder()
                                .code("TransactionConflict")
                                .build())
                        .build());

        Optional<com.warmconnect.model.BeneficiaryRequest> result =
                repository.matchDonation(
                        "request-5",
                        "donation-5",
                        "BLANKET",
                        2,
                        Instant.now());

        assertTrue(result.isEmpty());
    }

    private static Map<String, AttributeValue> requestItem(String id, String status) {
        return Map.of(
                "requestId", stringValue(id),
                "beneficiaryId", stringValue("beneficiary-1"),
                "itemType", stringValue("BLANKET"),
                "quantity", AttributeValue.builder().n("2").build(),
                "deliveryLocation", stringValue("North"),
                "urgency", stringValue("HIGH"),
                "status", stringValue(status),
                "createdAt", stringValue("2026-12-19T10:00:00Z"),
                "updatedAt", stringValue("2026-12-19T10:00:00Z"));
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }
}
