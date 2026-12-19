package com.warmconnect.repository;

import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.GetItemResponse;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DynamoDBUserRepositoryTest {

    private static final String TABLE_NAME = "WarmConnectUsers";

    private DynamoDbClient dynamoDbClient;
    private DynamoDBUserRepository repository;

    @BeforeEach
    void setUp() {
        dynamoDbClient = mock(DynamoDbClient.class);
        repository = new DynamoDBUserRepository(
                dynamoDbClient, TABLE_NAME, "email-index");
    }

    @Test
    void saveAtomicallyStoresUserAndUniqueEmailReservation() {
        User user = user("user-1", " Person@Example.org ");

        User saved = repository.save(user);

        assertEquals(user, saved);
        assertEquals("person@example.org", user.getEmail());
        ArgumentCaptor<TransactWriteItemsRequest> requestCaptor =
                ArgumentCaptor.forClass(TransactWriteItemsRequest.class);
        verify(dynamoDbClient).transactWriteItems(requestCaptor.capture());
        List<?> writes = requestCaptor.getValue().transactItems();
        assertEquals(2, writes.size());

        var userPut = requestCaptor.getValue().transactItems().get(0).put();
        assertEquals(TABLE_NAME, userPut.tableName());
        assertEquals("user-1", userPut.item().get("userId").s());
        assertEquals("USER", userPut.item().get("recordType").s());
        assertEquals("person@example.org", userPut.item().get("email").s());
        assertEquals("$2b$12$hash", userPut.item().get("passwordHash").s());
        assertEquals("DONOR", userPut.item().get("role").s());
        assertTrue(userPut.conditionExpression().contains("attribute_not_exists"));

        var reservationPut = requestCaptor.getValue().transactItems().get(1).put();
        assertEquals("EMAIL_RESERVATION", reservationPut.item().get("recordType").s());
        assertEquals("user-1", reservationPut.item().get("ownerUserId").s());
        assertFalse(reservationPut.item().containsKey("email"));
    }

    @Test
    void findByIdReadsUserFromPartitionKey() {
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(userItem("user-2")).build());

        User result = repository.findById("user-2").orElseThrow();

        assertEquals("user-2", result.getUserId());
        assertEquals("person@example.org", result.getEmail());
        assertEquals(UserRole.BENEFICIARY, result.getRole());
        assertEquals(Instant.parse("2026-12-19T10:00:00Z"), result.getCreatedAt());
        assertTrue(result.isEnabled());
    }

    @Test
    void findByEmailQueriesEmailGsiWithNormalizedEmail() {
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder()
                        .items(List.of(Map.of("userId", stringValue("user-3"))))
                        .build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(userItem("user-3")).build());

        User result = repository.findByEmail(" Person@Example.org ").orElseThrow();

        assertEquals("user-3", result.getUserId());
        ArgumentCaptor<QueryRequest> requestCaptor =
                ArgumentCaptor.forClass(QueryRequest.class);
        verify(dynamoDbClient).query(requestCaptor.capture());
        QueryRequest request = requestCaptor.getValue();
        assertEquals(TABLE_NAME, request.tableName());
        assertEquals("email-index", request.indexName());
        assertEquals("person@example.org", request.expressionAttributeValues()
                .get(":email").s());
        assertEquals(2, request.limit());
        verify(dynamoDbClient).getItem(any(GetItemRequest.class));
    }

    @Test
    void findByEmailFallsBackToStrongReservationLookupForNewlyWrittenUsers() {
        Map<String, AttributeValue> reservation = Map.of(
                "userId", stringValue("EMAIL#reserved"),
                "ownerUserId", stringValue("user-4"));
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().item(reservation).build())
                .thenReturn(GetItemResponse.builder().item(userItem("user-4")).build());

        User result = repository.findByEmail("person@example.org").orElseThrow();

        assertEquals("user-4", result.getUserId());
        ArgumentCaptor<GetItemRequest> requestCaptor =
                ArgumentCaptor.forClass(GetItemRequest.class);
        verify(dynamoDbClient, org.mockito.Mockito.times(2))
                .getItem(requestCaptor.capture());
        assertTrue(requestCaptor.getAllValues().stream()
                .allMatch(GetItemRequest::consistentRead));
    }

    @Test
    void missingEmailReturnsEmpty() {
        when(dynamoDbClient.query(any(QueryRequest.class)))
                .thenReturn(QueryResponse.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder().build());

        Optional<User> result = repository.findByEmail("missing@example.org");

        assertTrue(result.isEmpty());
    }

    @Test
    void transactionConflictWithExistingReservationIsDuplicateEmail() {
        when(dynamoDbClient.transactWriteItems(any(TransactWriteItemsRequest.class)))
                .thenThrow(TransactionCanceledException.builder().build());
        when(dynamoDbClient.getItem(any(GetItemRequest.class)))
                .thenReturn(GetItemResponse.builder()
                        .item(Map.of("ownerUserId", stringValue("other-user")))
                        .build());

        assertThrows(DuplicateEmailException.class,
                () -> repository.save(user("user-5", "person@example.org")));
    }

    private static User user(String id, String email) {
        User user = new User();
        user.setUserId(id);
        user.setFullName("Test Person");
        user.setEmail(email);
        user.setPasswordHash("$2b$12$hash");
        user.setPhone("+14155550123");
        user.setRole(UserRole.DONOR);
        user.setEnabled(true);
        user.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return user;
    }

    private static Map<String, AttributeValue> userItem(String id) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("userId", stringValue(id));
        item.put("recordType", stringValue("USER"));
        item.put("fullName", stringValue("Test Person"));
        item.put("email", stringValue("person@example.org"));
        item.put("passwordHash", stringValue("$2b$12$hash"));
        item.put("phone", stringValue("+14155550123"));
        item.put("role", stringValue("BENEFICIARY"));
        item.put("enabled", AttributeValue.builder().bool(true).build());
        item.put("createdAt", stringValue("2026-12-19T10:00:00Z"));
        return item;
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }
}
