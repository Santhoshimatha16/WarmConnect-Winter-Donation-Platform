package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemResponse;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanResponse;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDBDonationRepositoryTest {

    private static final String TABLE_NAME = "WarmConnectDonations";
    private static final String DONOR_INDEX_NAME = "donorId-index";

    private DynamoDbClient dynamoDbClient;
    private DynamoDBDonationRepository repository;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        repository = new DynamoDBDonationRepository(
                dynamoDbClient, TABLE_NAME, DONOR_INDEX_NAME);
    }

    @Test
    void savePersistsEveryDonationField() {
        Instant createdAt = Instant.parse("2026-12-19T10:00:00Z");
        Donation donation = donation("donation-1", "volunteer-1", createdAt);
        when(dynamoDbClient.putItem(any(PutItemRequest.class)))
                .thenReturn(PutItemResponse.builder().build());

        Donation saved = repository.save(donation);

        ArgumentCaptor<PutItemRequest> requestCaptor =
                ArgumentCaptor.forClass(PutItemRequest.class);
        verify(dynamoDbClient).putItem(requestCaptor.capture());
        PutItemRequest request = requestCaptor.getValue();
        Map<String, AttributeValue> item = request.item();

        assertEquals(TABLE_NAME, request.tableName());
        assertEquals("donation-1", item.get("donationId").s());
        assertEquals("donor-1", item.get("donorId").s());
        assertEquals("Donor", item.get("donorName").s());
        assertEquals("BLANKET", item.get("itemType").s());
        assertEquals("3", item.get("quantity").n());
        assertEquals("Pickup point", item.get("pickupLocation").s());
        assertEquals("volunteer-1", item.get("volunteerId").s());
        assertEquals("AVAILABLE", item.get("status").s());
        assertEquals(createdAt.toString(), item.get("createdAt").s());
        assertEquals(donation, saved);
    }

    @Test
    void saveOmitsNullOptionalFields() {
        Donation donation = donation("donation-2", null, null);
        donation.setDonorId(null);
        when(dynamoDbClient.putItem(any(PutItemRequest.class)))
                .thenReturn(PutItemResponse.builder().build());

        repository.save(donation);

        ArgumentCaptor<PutItemRequest> requestCaptor =
                ArgumentCaptor.forClass(PutItemRequest.class);
        verify(dynamoDbClient).putItem(requestCaptor.capture());
        Map<String, AttributeValue> item = requestCaptor.getValue().item();

        assertFalse(item.containsKey("volunteerId"));
        assertFalse(item.containsKey("donorId"));
        assertFalse(item.containsKey("createdAt"));
    }

    @Test
    void attachImageConditionallyStoresOnlyThePrivateObjectKey() {
        Map<String, AttributeValue> updated = item("donation-image");
        updated.put("imageKey", stringValue("donations/server-generated.png"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updated).build());

        Donation result = repository.attachImage(
                "donation-image", "donor-1", "donations/server-generated.png")
                .orElseThrow();

        assertTrue(result.isImageAvailable());
        assertEquals("donations/server-generated.png", result.getImageKey());
        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        UpdateItemRequest request = requestCaptor.getValue();
        assertTrue(request.conditionExpression().contains("attribute_not_exists(#imageKey)"));
        assertTrue(request.conditionExpression().contains("#donorId = :donorId"));
        assertEquals(ReturnValue.ALL_NEW, request.returnValues());
    }

    @Test
    void findByIdReturnsEmptyWhenRecordDoesNotExist() {
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().build());

        Optional<Donation> result = repository.findById("missing");

        assertTrue(result.isEmpty());
    }

    @Test
    void findByIdMapsDonationAndLeavesMissingOptionalFieldsNull() {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("donationId", stringValue("donation-3"));
        item.put("donorName", stringValue("Donor"));
        item.put("itemType", stringValue("JACKET"));
        item.put("quantity", numberValue("2"));
        item.put("pickupLocation", stringValue("Pickup point"));
        item.put("status", stringValue("AVAILABLE"));
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(item).build());

        Donation result = repository.findById("donation-3").orElseThrow();

        assertEquals("donation-3", result.getDonationId());
        assertNull(result.getDonorId());
        assertEquals("Donor", result.getDonorName());
        assertEquals("JACKET", result.getItemType());
        assertEquals(2, result.getQuantity());
        assertEquals("Pickup point", result.getPickupLocation());
        assertNull(result.getVolunteerId());
        assertEquals("AVAILABLE", result.getStatus());
        assertNull(result.getCreatedAt());
    }

    @Test
    void findByIdMapsPresentOptionalFields() {
        Instant createdAt = Instant.parse("2026-12-19T10:00:00Z");
        Map<String, AttributeValue> item = item("donation-6");
        item.put("volunteerId", stringValue("volunteer-2"));
        item.put("createdAt", stringValue(createdAt.toString()));
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(item).build());

        Donation result = repository.findById("donation-6").orElseThrow();

        assertEquals("volunteer-2", result.getVolunteerId());
        assertEquals(createdAt, result.getCreatedAt());
    }

    @Test
    void findAllReadsEveryScanPage() {
        Map<String, AttributeValue> firstPageKey =
                Map.of("donationId", stringValue("donation-4"));
        when(dynamoDbClient.scan(any(ScanRequest.class)))
                .thenReturn(ScanResponse.builder()
                        .items(List.of(item("donation-4")))
                        .lastEvaluatedKey(firstPageKey)
                        .build())
                .thenReturn(ScanResponse.builder()
                        .items(List.of(item("donation-5")))
                        .build());

        var result = repository.findAll();

        assertEquals(2, result.size());
        assertEquals("donation-4", result.get(0).getDonationId());
        assertEquals("donation-5", result.get(1).getDonationId());

        ArgumentCaptor<ScanRequest> requestCaptor =
                ArgumentCaptor.forClass(ScanRequest.class);
        verify(dynamoDbClient, times(2)).scan(requestCaptor.capture());
        assertEquals(
                firstPageKey,
                requestCaptor.getAllValues().get(1).exclusiveStartKey());
    }

    @Test
    void findByDonorIdQueriesEveryIndexPage() {
        Map<String, AttributeValue> firstPageKey =
                Map.of("donationId", stringValue("donation-4"));
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder()
                        .items(List.of(item("donation-4")))
                        .lastEvaluatedKey(firstPageKey)
                        .build())
                .thenReturn(QueryResponse.builder()
                        .items(List.of(item("donation-5")))
                        .build());

        List<Donation> result = repository.findByDonorId("donor-1");

        assertEquals(2, result.size());
        ArgumentCaptor<QueryRequest> requestCaptor =
                ArgumentCaptor.forClass(QueryRequest.class);
        verify(dynamoDbClient, times(2)).query(requestCaptor.capture());
        QueryRequest first = requestCaptor.getAllValues().get(0);
        assertEquals(DONOR_INDEX_NAME, first.indexName());
        assertEquals("donor-1", first.expressionAttributeValues().get(":donorId").s());
        assertEquals(firstPageKey,
                requestCaptor.getAllValues().get(1).exclusiveStartKey());
    }

    @Test
    void updateDetailsOnlyWritesEditableFieldsAndRequiresAvailableUnmatchedItem() {
        Map<String, AttributeValue> updatedItem = item("donation-7");
        updatedItem.put("itemType", stringValue("JACKET"));
        updatedItem.put("quantity", numberValue("5"));
        updatedItem.put("pickupLocation", stringValue("Updated pickup"));
        updatedItem.put("volunteerId", stringValue("volunteer-3"));
        updatedItem.put("createdAt", stringValue("2026-12-19T10:00:00Z"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updatedItem).build());

        Donation result = repository.updateDetails(
                "donation-7", null, "JACKET", 5, "Updated pickup")
                .orElseThrow();

        assertEquals("Donor", result.getDonorName());
        assertEquals("JACKET", result.getItemType());
        assertEquals(5, result.getQuantity());
        assertEquals("Updated pickup", result.getPickupLocation());
        assertEquals("AVAILABLE", result.getStatus());
        assertEquals("volunteer-3", result.getVolunteerId());
        assertEquals(Instant.parse("2026-12-19T10:00:00Z"), result.getCreatedAt());

        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        UpdateItemRequest request = requestCaptor.getValue();
        assertEquals(TABLE_NAME, request.tableName());
        assertEquals("donation-7", request.key().get("donationId").s());
        assertEquals(ReturnValue.ALL_NEW, request.returnValues());
        assertTrue(request.conditionExpression().contains("attribute_exists"));
        assertTrue(request.conditionExpression().contains("#status = :available"));
        assertTrue(request.conditionExpression().contains(
                "attribute_not_exists(#beneficiaryRequestId)"));
        assertFalse(request.updateExpression().contains("#donorName"));
        assertTrue(request.updateExpression().contains("#itemType"));
        assertTrue(request.updateExpression().contains("#quantity"));
        assertTrue(request.updateExpression().contains("#pickupLocation"));
        assertFalse(request.updateExpression().contains("#status"));
        assertFalse(request.updateExpression().contains("#volunteerId"));
        assertFalse(request.updateExpression().contains("#createdAt"));
    }

    @Test
    void updateDetailsReturnsEmptyWhenConditionalWriteFindsNoItem() {
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenThrow(ConditionalCheckFailedException.builder().build());

        Optional<Donation> result = repository.updateDetails(
                "missing", null, "BLANKET", 1, "Pickup");

        assertTrue(result.isEmpty());
    }

    @Test
    void donorDetailUpdateConditionIncludesOwnerId() {
        Map<String, AttributeValue> updated = item("donation-7");
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updated).build());

        repository.updateDetails(
                "donation-7", "donor-1", "JACKET", 2, "Pickup").orElseThrow();

        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        UpdateItemRequest request = requestCaptor.getValue();
        assertTrue(request.conditionExpression().contains("#donorId = :donorId"));
        assertEquals("donor-1", request.expressionAttributeValues().get(":donorId").s());
    }

    @Test
    void cancellationUsesOwnerStatusAndUnmatchedConditionalWrite() {
        Map<String, AttributeValue> cancelled = item("donation-1");
        cancelled.put("status", stringValue("CANCELLED"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(cancelled).build());

        assertEquals("CANCELLED",
                repository.cancelAvailableDonation("donation-1", "donor-1")
                        .orElseThrow().getStatus());

        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        UpdateItemRequest request = requestCaptor.getValue();
        assertTrue(request.conditionExpression().contains("#donorId = :donorId"));
        assertTrue(request.conditionExpression().contains("#status = :available"));
        assertTrue(request.conditionExpression().contains(
                "attribute_not_exists(#beneficiaryRequestId)"));
    }

    @Test
    void cancellationReturnsEmptyWhenConditionalWriteFails() {
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenThrow(ConditionalCheckFailedException.builder().build());

        assertTrue(repository.cancelAvailableDonation("donation-1", "donor-1").isEmpty());
    }

    @Test
    void updateStatusUsesExpectedStatusAndOnlyChangesStatusAndRequestedAssignment() {
        Map<String, AttributeValue> updatedItem = item("donation-8");
        updatedItem.put("status", stringValue("ASSIGNED"));
        updatedItem.put("volunteerId", stringValue("volunteer-4"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updatedItem).build());

        Donation result = repository.updateStatus(
                "donation-8",
                DonationStatus.AVAILABLE,
                DonationStatus.ASSIGNED,
                "volunteer-4",
                false).orElseThrow();

        assertEquals("ASSIGNED", result.getStatus());
        assertEquals("volunteer-4", result.getVolunteerId());

        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        UpdateItemRequest request = requestCaptor.getValue();
        assertTrue(request.conditionExpression().contains("#status = :expectedStatus"));
        assertEquals("AVAILABLE", request.expressionAttributeValues()
                .get(":expectedStatus").s());
        assertEquals("ASSIGNED", request.expressionAttributeValues().get(":status").s());
        assertEquals("volunteer-4", request.expressionAttributeValues()
                .get(":volunteerId").s());
    }

    @Test
    void updateStatusRemovesVolunteerWhenAssignmentIsReleased() {
        Map<String, AttributeValue> updatedItem = item("donation-9");
        updatedItem.put("status", stringValue("AVAILABLE"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updatedItem).build());

        Donation result = repository.updateStatus(
                "donation-9",
                DonationStatus.ASSIGNED,
                DonationStatus.AVAILABLE,
                null,
                true).orElseThrow();

        assertEquals("AVAILABLE", result.getStatus());
        assertNull(result.getVolunteerId());

        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        assertTrue(requestCaptor.getValue().updateExpression().contains("REMOVE #volunteerId"));
    }

    @Test
    void otherStatusTransitionsDoNotWriteVolunteerId() {
        Map<String, AttributeValue> updatedItem = item("donation-12");
        updatedItem.put("status", stringValue("PICKED_UP"));
        updatedItem.put("volunteerId", stringValue("volunteer-5"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updatedItem).build());

        Donation result = repository.updateStatus(
                "donation-12",
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                null,
                false).orElseThrow();

        assertEquals("volunteer-5", result.getVolunteerId());
        ArgumentCaptor<UpdateItemRequest> requestCaptor =
                ArgumentCaptor.forClass(UpdateItemRequest.class);
        verify(dynamoDbClient).updateItem(requestCaptor.capture());
        assertEquals("SET #status = :status", requestCaptor.getValue().updateExpression());
    }

    @Test
    void updateStatusReturnsEmptyWhenConditionalWriteFails() {
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenThrow(ConditionalCheckFailedException.builder().build());

        Optional<Donation> result = repository.updateStatus(
                "donation-10",
                DonationStatus.AVAILABLE,
                DonationStatus.CANCELLED,
                null,
                false);

        assertTrue(result.isEmpty());
    }

    @Test
    void updateStatusRejectsInvalidTransitionBeforeCallingDynamoDb() {
        Optional<Donation> result = repository.updateStatus(
                "donation-11",
                DonationStatus.AVAILABLE,
                DonationStatus.PICKED_UP,
                null,
                false);

        assertTrue(result.isEmpty());
        verify(dynamoDbClient, org.mockito.Mockito.never())
                .updateItem(any(UpdateItemRequest.class));
    }

    private static Donation donation(
            String donationId,
            String volunteerId,
            Instant createdAt) {
        Donation donation = new Donation();
        donation.setDonationId(donationId);
        donation.setDonorId("donor-1");
        donation.setDonorName("Donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(3);
        donation.setPickupLocation("Pickup point");
        donation.setVolunteerId(volunteerId);
        donation.setStatus("AVAILABLE");
        donation.setCreatedAt(createdAt);
        return donation;
    }

    private static Map<String, AttributeValue> item(String donationId) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("donationId", stringValue(donationId));
        item.put("donorId", stringValue("donor-1"));
        item.put("donorName", stringValue("Donor"));
        item.put("itemType", stringValue("BLANKET"));
        item.put("quantity", numberValue("1"));
        item.put("pickupLocation", stringValue("Pickup point"));
        item.put("status", stringValue("AVAILABLE"));
        return item;
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static AttributeValue numberValue(String value) {
        return AttributeValue.builder().n(value).build();
    }
}
