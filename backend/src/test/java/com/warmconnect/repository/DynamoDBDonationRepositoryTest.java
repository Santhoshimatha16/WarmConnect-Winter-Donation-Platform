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

    private DynamoDbClient dynamoDbClient;
    private DynamoDBDonationRepository repository;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        repository = new DynamoDBDonationRepository(dynamoDbClient, TABLE_NAME);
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
        when(dynamoDbClient.putItem(any(PutItemRequest.class)))
                .thenReturn(PutItemResponse.builder().build());

        repository.save(donation);

        ArgumentCaptor<PutItemRequest> requestCaptor =
                ArgumentCaptor.forClass(PutItemRequest.class);
        verify(dynamoDbClient).putItem(requestCaptor.capture());
        Map<String, AttributeValue> item = requestCaptor.getValue().item();

        assertFalse(item.containsKey("volunteerId"));
        assertFalse(item.containsKey("createdAt"));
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
    void updateDetailsOnlyWritesEditableFieldsAndRequiresExistingItem() {
        Map<String, AttributeValue> updatedItem = item("donation-7");
        updatedItem.put("donorName", stringValue("Updated donor"));
        updatedItem.put("itemType", stringValue("JACKET"));
        updatedItem.put("quantity", numberValue("5"));
        updatedItem.put("pickupLocation", stringValue("Updated pickup"));
        updatedItem.put("volunteerId", stringValue("volunteer-3"));
        updatedItem.put("createdAt", stringValue("2026-12-19T10:00:00Z"));
        when(dynamoDbClient.updateItem(any(UpdateItemRequest.class)))
                .thenReturn(UpdateItemResponse.builder().attributes(updatedItem).build());

        Donation result = repository.updateDetails(
                "donation-7", "Updated donor", "JACKET", 5, "Updated pickup")
                .orElseThrow();

        assertEquals("Updated donor", result.getDonorName());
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
        assertTrue(request.updateExpression().contains("#donorName"));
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
                "missing", "Donor", "BLANKET", 1, "Pickup");

        assertTrue(result.isEmpty());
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
