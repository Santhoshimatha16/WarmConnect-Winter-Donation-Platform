package com.warmconnect.repository;

import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Repository
@Profile("!local")
public class DynamoDBUserRepository implements UserRepository {

    private static final String EMAIL_INDEX_NAME = "email-index";
    private static final String USER_RECORD_TYPE = "USER";
    private static final String EMAIL_RESERVATION_RECORD_TYPE = "EMAIL_RESERVATION";

    private final DynamoDbClient dynamoDbClient;
    private final String tableName;
    private final String emailIndexName;

    public DynamoDBUserRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.users-table-name:WarmConnectUsers}") String tableName,
            @Value("${aws.dynamodb.users-email-index-name:email-index}") String emailIndexName) {
        this.dynamoDbClient = dynamoDbClient;
        this.tableName = tableName;
        this.emailIndexName = emailIndexName;
    }

    @Override
    public User save(User user) {
        String email = normalizeEmail(user.getEmail());
        user.setEmail(email);

        Map<String, AttributeValue> userItem = userItem(user);
        Map<String, AttributeValue> reservationItem = Map.of(
                "userId", stringValue(emailReservationKey(email)),
                "recordType", stringValue(EMAIL_RESERVATION_RECORD_TYPE),
                "ownerUserId", stringValue(user.getUserId()));

        TransactWriteItemsRequest request = TransactWriteItemsRequest.builder()
                .transactItems(
                        conditionalPut(userItem),
                        conditionalPut(reservationItem))
                .build();

        try {
            dynamoDbClient.transactWriteItems(request);
            return user;
        } catch (TransactionCanceledException exception) {
            if (getItem(emailReservationKey(email)).isPresent()) {
                throw new DuplicateEmailException();
            }
            throw exception;
        }
    }

    @Override
    public Optional<User> findById(String userId) {
        Optional<Map<String, AttributeValue>> item = getItem(userId);
        if (item.isEmpty()
                || !USER_RECORD_TYPE.equals(readString(item.get(), "recordType"))) {
            return Optional.empty();
        }
        return Optional.of(toUser(item.get()));
    }

    @Override
    public Optional<User> findByEmail(String email) {
        String normalizedEmail = normalizeEmail(email);
        QueryRequest query = QueryRequest.builder()
                .tableName(tableName)
                .indexName(emailIndexName)
                .keyConditionExpression("#email = :email")
                .expressionAttributeNames(Map.of("#email", "email"))
                .expressionAttributeValues(Map.of(":email", stringValue(normalizedEmail)))
                .limit(2)
                .build();

        List<Map<String, AttributeValue>> matches =
                dynamoDbClient.query(query).items();
        if (matches.size() > 1) {
            throw new IllegalStateException("Email index contains duplicate user records");
        }
        if (!matches.isEmpty()) {
            String userId = readString(matches.get(0), "userId");
            if (userId == null) {
                throw new IllegalStateException("Email index entry is missing its user key");
            }
            return findById(userId);
        }

        Optional<Map<String, AttributeValue>> reservation =
                getItem(emailReservationKey(normalizedEmail));
        if (reservation.isEmpty()) {
            return Optional.empty();
        }

        String ownerUserId = readString(reservation.get(), "ownerUserId");
        if (ownerUserId == null) {
            throw new IllegalStateException("Email reservation is missing its user reference");
        }
        return findById(ownerUserId);
    }

    @Override
    public List<String> findEnabledUserIdsByRole(UserRole role) {
        List<String> userIds = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            ScanRequest.Builder builder = ScanRequest.builder()
                    .tableName(tableName)
                    .filterExpression(
                            "#recordType = :user AND #role = :role AND #enabled = :enabled")
                    .projectionExpression("#userId")
                    .expressionAttributeNames(Map.of(
                            "#recordType", "recordType",
                            "#role", "role",
                            "#enabled", "enabled",
                            "#userId", "userId"))
                    .expressionAttributeValues(Map.of(
                            ":user", stringValue(USER_RECORD_TYPE),
                            ":role", stringValue(role.name()),
                            ":enabled", AttributeValue.builder().bool(true).build()))
                    .consistentRead(true);
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.scan(builder.build());
            response.items().stream()
                    .map(item -> readString(item, "userId"))
                    .filter(userId -> userId != null && !userId.isBlank())
                    .forEach(userIds::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return userIds;
    }

    private TransactWriteItem conditionalPut(Map<String, AttributeValue> item) {
        Put put = Put.builder()
                .tableName(tableName)
                .item(item)
                .conditionExpression("attribute_not_exists(#userId)")
                .expressionAttributeNames(Map.of("#userId", "userId"))
                .build();
        return TransactWriteItem.builder().put(put).build();
    }

    private Optional<Map<String, AttributeValue>> getItem(String userId) {
        Map<String, AttributeValue> item = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(tableName)
                .key(Map.of("userId", stringValue(userId)))
                .consistentRead(true)
                .build()).item();
        return item == null || item.isEmpty() ? Optional.empty() : Optional.of(item);
    }

    private Map<String, AttributeValue> userItem(User user) {
        return Map.of(
                "userId", stringValue(user.getUserId()),
                "recordType", stringValue(USER_RECORD_TYPE),
                "fullName", stringValue(user.getFullName()),
                "email", stringValue(user.getEmail()),
                "passwordHash", stringValue(user.getPasswordHash()),
                "phone", stringValue(user.getPhone()),
                "role", stringValue(user.getRole().name()),
                "enabled", AttributeValue.builder().bool(user.isEnabled()).build(),
                "createdAt", stringValue(user.getCreatedAt().toString()));
    }

    private User toUser(Map<String, AttributeValue> item) {
        User user = new User();
        user.setUserId(readString(item, "userId"));
        user.setFullName(readString(item, "fullName"));
        user.setEmail(readString(item, "email"));
        user.setPasswordHash(readString(item, "passwordHash"));
        user.setPhone(readString(item, "phone"));
        user.setRole(UserRole.valueOf(readString(item, "role")));
        AttributeValue enabled = item.get("enabled");
        user.setEnabled(enabled != null && Boolean.TRUE.equals(enabled.bool()));
        String createdAt = readString(item, "createdAt");
        user.setCreatedAt(createdAt == null ? null : Instant.parse(createdAt));
        return user;
    }

    private static String readString(Map<String, AttributeValue> item, String name) {
        AttributeValue value = item.get(name);
        return value == null ? null : value.s();
    }

    private static AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email must not be null");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String emailReservationKey(String email) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(email.getBytes(StandardCharsets.UTF_8));
            return "EMAIL#" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
