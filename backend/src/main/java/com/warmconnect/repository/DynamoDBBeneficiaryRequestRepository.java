package com.warmconnect.repository;

import com.warmconnect.exception.BeneficiaryRequestConflictException;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.RequestUrgency;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.Update;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@Profile("!local")
public class DynamoDBBeneficiaryRequestRepository implements BeneficiaryRequestRepository {

    private final DynamoDbClient dynamoDbClient;
    private final String requestTable;
    private final String donationTable;
    private final String beneficiaryIndex;
    private final String statusIndex;

    public DynamoDBBeneficiaryRequestRepository(
            DynamoDbClient dynamoDbClient,
            @Value("${aws.dynamodb.beneficiary-request-table-name}") String requestTable,
            @Value("${aws.dynamodb.table-name}") String donationTable,
            @Value("${aws.dynamodb.beneficiary-request-beneficiary-index}") String beneficiaryIndex,
            @Value("${aws.dynamodb.beneficiary-request-status-index}") String statusIndex) {
        this.dynamoDbClient = dynamoDbClient;
        this.requestTable = requestTable;
        this.donationTable = donationTable;
        this.beneficiaryIndex = beneficiaryIndex;
        this.statusIndex = statusIndex;
    }

    @Override
    public BeneficiaryRequest save(BeneficiaryRequest request) {
        Map<String, AttributeValue> item = toItem(request);
        try {
            dynamoDbClient.putItem(PutItemRequest.builder()
                    .tableName(requestTable)
                    .item(item)
                    .conditionExpression("attribute_not_exists(#requestId)")
                    .expressionAttributeNames(Map.of("#requestId", "requestId"))
                    .build());
            return request;
        } catch (ConditionalCheckFailedException exception) {
            throw new BeneficiaryRequestConflictException(
                    "Beneficiary request already exists");
        }
    }

    @Override
    public Optional<BeneficiaryRequest> findById(String requestId) {
        Map<String, AttributeValue> item = dynamoDbClient.getItem(GetItemRequest.builder()
                .tableName(requestTable)
                .key(Map.of("requestId", stringValue(requestId)))
                .consistentRead(true)
                .build()).item();
        return item == null || item.isEmpty()
                ? Optional.empty()
                : Optional.of(toRequest(item));
    }

    @Override
    public Optional<BeneficiaryRequest> attachImage(
            String requestId,
            String expectedBeneficiaryId,
            String imageKey) {
        Map<String, String> names = Map.of(
                "#requestId", "requestId",
                "#beneficiaryId", "beneficiaryId",
                "#imageKey", "imageKey");
        Map<String, AttributeValue> values = Map.of(
                ":beneficiaryId", stringValue(expectedBeneficiaryId),
                ":imageKey", stringValue(imageKey));
        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(requestTable)
                    .key(Map.of("requestId", stringValue(requestId)))
                    .updateExpression("SET #imageKey = :imageKey")
                    .conditionExpression(
                            "attribute_exists(#requestId) AND #beneficiaryId = :beneficiaryId "
                                    + "AND attribute_not_exists(#imageKey)")
                    .expressionAttributeNames(names)
                    .expressionAttributeValues(values)
                    .returnValues(ReturnValue.ALL_NEW)
                    .build());
            return Optional.of(toRequest(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    @Override
    public List<BeneficiaryRequest> findByBeneficiaryId(String beneficiaryId) {
        List<BeneficiaryRequest> results = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(requestTable)
                    .indexName(beneficiaryIndex)
                    .keyConditionExpression("#beneficiaryId = :beneficiaryId")
                    .expressionAttributeNames(Map.of("#beneficiaryId", "beneficiaryId"))
                    .expressionAttributeValues(Map.of(
                            ":beneficiaryId", stringValue(beneficiaryId)));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            response.items().stream().map(this::toRequest).forEach(results::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return results;
    }

    @Override
    public List<BeneficiaryRequest> findAll(BeneficiaryRequestStatus status) {
        if (status == null) {
            List<BeneficiaryRequest> results = new ArrayList<>();
            Map<String, AttributeValue> startKey = null;
            do {
                ScanRequest.Builder builder = ScanRequest.builder().tableName(requestTable);
                if (startKey != null && !startKey.isEmpty()) {
                    builder.exclusiveStartKey(startKey);
                }
                var response = dynamoDbClient.scan(builder.build());
                response.items().stream().map(this::toRequest).forEach(results::add);
                startKey = response.lastEvaluatedKey();
            } while (startKey != null && !startKey.isEmpty());
            return results;
        }

        List<BeneficiaryRequest> results = new ArrayList<>();
        Map<String, AttributeValue> startKey = null;
        do {
            QueryRequest.Builder builder = QueryRequest.builder()
                    .tableName(requestTable)
                    .indexName(statusIndex)
                    .keyConditionExpression("#status = :status")
                    .expressionAttributeNames(Map.of("#status", "status"))
                    .expressionAttributeValues(Map.of(
                            ":status", stringValue(status.name())));
            if (startKey != null && !startKey.isEmpty()) {
                builder.exclusiveStartKey(startKey);
            }
            var response = dynamoDbClient.query(builder.build());
            response.items().stream().map(this::toRequest).forEach(results::add);
            startKey = response.lastEvaluatedKey();
        } while (startKey != null && !startKey.isEmpty());
        return results;
    }

    @Override
    public Optional<BeneficiaryRequest> approve(
            String requestId,
            String reviewerId,
            Instant reviewedAt) {
        return updateReview(requestId, reviewerId, null, reviewedAt);
    }

    @Override
    public Optional<BeneficiaryRequest> reject(
            String requestId,
            String reviewerId,
            String reason,
            Instant reviewedAt) {
        return updateReview(requestId, reviewerId, reason, reviewedAt);
    }

    private Optional<BeneficiaryRequest> updateReview(
            String requestId,
            String reviewerId,
            String reason,
            Instant reviewedAt) {
        boolean rejecting = reason != null;
        Map<String, String> names = new HashMap<>(Map.of(
                "#requestId", "requestId",
                "#status", "status",
                "#reviewedBy", "reviewedBy",
                "#reviewedAt", "reviewedAt",
                "#updatedAt", "updatedAt"));
        Map<String, AttributeValue> values = new HashMap<>(Map.of(
                ":pending", stringValue(BeneficiaryRequestStatus.PENDING.name()),
                ":status", stringValue((rejecting
                        ? BeneficiaryRequestStatus.REJECTED
                        : BeneficiaryRequestStatus.APPROVED).name()),
                ":reviewerId", stringValue(reviewerId),
                ":reviewedAt", stringValue(reviewedAt.toString())));
        String expression = "SET #status = :status, #reviewedBy = :reviewerId, "
                + "#reviewedAt = :reviewedAt, #updatedAt = :reviewedAt";
        if (rejecting) {
            names.put("#rejectionReason", "rejectionReason");
            values.put(":reason", stringValue(reason));
            expression += ", #rejectionReason = :reason";
        }
        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(requestTable)
                    .key(Map.of("requestId", stringValue(requestId)))
                    .updateExpression(expression)
                    .conditionExpression("attribute_exists(#requestId) AND #status = :pending")
                    .expressionAttributeNames(names)
                    .expressionAttributeValues(values)
                    .returnValues(ReturnValue.ALL_NEW)
                    .build());
            return Optional.of(toRequest(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<BeneficiaryRequest> cancel(
            String requestId,
            String beneficiaryId,
            Instant updatedAt) {
        Map<String, String> names = Map.of(
                "#requestId", "requestId",
                "#beneficiaryId", "beneficiaryId",
                "#status", "status",
                "#matchedDonationId", "matchedDonationId",
                "#updatedAt", "updatedAt");
        Map<String, AttributeValue> values = Map.of(
                ":beneficiaryId", stringValue(beneficiaryId),
                ":pending", stringValue(BeneficiaryRequestStatus.PENDING.name()),
                ":approved", stringValue(BeneficiaryRequestStatus.APPROVED.name()),
                ":cancelled", stringValue(BeneficiaryRequestStatus.CANCELLED.name()),
                ":updatedAt", stringValue(updatedAt.toString()));
        try {
            UpdateItemResponse response = dynamoDbClient.updateItem(UpdateItemRequest.builder()
                    .tableName(requestTable)
                    .key(Map.of("requestId", stringValue(requestId)))
                    .updateExpression("SET #status = :cancelled, #updatedAt = :updatedAt")
                    .conditionExpression("attribute_exists(#requestId) "
                            + "AND #beneficiaryId = :beneficiaryId "
                            + "AND (#status = :pending OR #status = :approved) "
                            + "AND attribute_not_exists(#matchedDonationId)")
                    .expressionAttributeNames(names)
                    .expressionAttributeValues(values)
                    .returnValues(ReturnValue.ALL_NEW)
                    .build());
            return Optional.of(toRequest(response.attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<BeneficiaryRequest> matchDonation(
            String requestId,
            String donationId,
            String itemType,
            int requestedQuantity,
            Instant updatedAt) {
        Map<String, String> donationNames = Map.of(
                "#donationId", "donationId",
                "#status", "status",
                "#itemType", "itemType",
                "#quantity", "quantity",
                "#beneficiaryRequestId", "beneficiaryRequestId");
        Map<String, AttributeValue> donationValues = Map.of(
                ":available", stringValue("AVAILABLE"),
                ":itemType", stringValue(itemType),
                ":quantity", numberValue(requestedQuantity),
                ":requestId", stringValue(requestId));
        Update donationUpdate = Update.builder()
                .tableName(donationTable)
                .key(Map.of("donationId", stringValue(donationId)))
                .updateExpression("SET #beneficiaryRequestId = :requestId")
                .conditionExpression("attribute_exists(#donationId) "
                        + "AND #status = :available AND #itemType = :itemType "
                        + "AND #quantity >= :quantity "
                        + "AND attribute_not_exists(#beneficiaryRequestId)")
                .expressionAttributeNames(donationNames)
                .expressionAttributeValues(donationValues)
                .build();

        Update requestUpdate = Update.builder()
                .tableName(requestTable)
                .key(Map.of("requestId", stringValue(requestId)))
                .updateExpression("SET #matchedDonationId = :donationId, "
                        + "#updatedAt = :updatedAt")
                .conditionExpression("attribute_exists(#requestId) "
                        + "AND #status = :approved "
                        + "AND #itemType = :itemType "
                        + "AND #quantity = :quantity "
                        + "AND attribute_not_exists(#matchedDonationId)")
                .expressionAttributeNames(Map.of(
                        "#requestId", "requestId",
                        "#status", "status",
                        "#itemType", "itemType",
                        "#quantity", "quantity",
                        "#matchedDonationId", "matchedDonationId",
                        "#updatedAt", "updatedAt"))
                .expressionAttributeValues(Map.of(
                        ":approved", stringValue(BeneficiaryRequestStatus.APPROVED.name()),
                        ":itemType", stringValue(itemType),
                        ":quantity", numberValue(requestedQuantity),
                        ":donationId", stringValue(donationId),
                        ":updatedAt", stringValue(updatedAt.toString())))
                .build();

        try {
            dynamoDbClient.transactWriteItems(TransactWriteItemsRequest.builder()
                    .transactItems(
                            TransactWriteItem.builder().update(donationUpdate).build(),
                            TransactWriteItem.builder().update(requestUpdate).build())
                    .build());
            return findById(requestId);
        } catch (TransactionCanceledException exception) {
            if (hasConditionalFailure(exception)) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public Optional<BeneficiaryRequest> fulfill(
            String requestId,
            String donationId,
            String fulfilledBy,
            Instant fulfilledAt) {
        UpdateItemRequest request = UpdateItemRequest.builder()
                .tableName(requestTable)
                .key(Map.of("requestId", stringValue(requestId)))
                .updateExpression("SET #status = :fulfilled, #fulfilledBy = :fulfilledBy, "
                        + "#fulfilledAt = :fulfilledAt, #updatedAt = :fulfilledAt")
                .conditionExpression("attribute_exists(#requestId) "
                        + "AND #status = :approved "
                        + "AND #matchedDonationId = :donationId")
                .expressionAttributeNames(Map.of(
                        "#requestId", "requestId",
                        "#status", "status",
                        "#matchedDonationId", "matchedDonationId",
                        "#fulfilledBy", "fulfilledBy",
                        "#fulfilledAt", "fulfilledAt",
                        "#updatedAt", "updatedAt"))
                .expressionAttributeValues(Map.of(
                        ":approved", stringValue(BeneficiaryRequestStatus.APPROVED.name()),
                        ":fulfilled", stringValue(BeneficiaryRequestStatus.FULFILLED.name()),
                        ":donationId", stringValue(donationId),
                        ":fulfilledBy", stringValue(fulfilledBy),
                        ":fulfilledAt", stringValue(fulfilledAt.toString())))
                .returnValues(ReturnValue.ALL_NEW)
                .build();
        try {
            return Optional.of(toRequest(dynamoDbClient.updateItem(request).attributes()));
        } catch (ConditionalCheckFailedException exception) {
            return Optional.empty();
        }
    }

    private boolean hasConditionalFailure(TransactionCanceledException exception) {
        return exception.cancellationReasons() != null
                && exception.cancellationReasons().stream()
                .anyMatch(reason -> "ConditionalCheckFailed".equals(reason.code())
                        || "TransactionConflict".equals(reason.code()));
    }

    private Map<String, AttributeValue> toItem(BeneficiaryRequest request) {
        Map<String, AttributeValue> item = new HashMap<>();
        item.put("requestId", stringValue(request.getRequestId()));
        item.put("beneficiaryId", stringValue(request.getBeneficiaryId()));
        item.put("itemType", stringValue(request.getItemType()));
        item.put("quantity", numberValue(request.getQuantity()));
        item.put("deliveryLocation", stringValue(request.getDeliveryLocation()));
        item.put("urgency", stringValue(request.getUrgency().name()));
        item.put("status", stringValue(request.getStatus().name()));
        item.put("createdAt", stringValue(request.getCreatedAt().toString()));
        item.put("updatedAt", stringValue(request.getUpdatedAt().toString()));
        addString(item, "reviewedBy", request.getReviewedBy());
        addInstant(item, "reviewedAt", request.getReviewedAt());
        addString(item, "rejectionReason", request.getRejectionReason());
        addString(item, "matchedDonationId", request.getMatchedDonationId());
        addString(item, "fulfilledBy", request.getFulfilledBy());
        addInstant(item, "fulfilledAt", request.getFulfilledAt());
        addString(item, "imageKey", request.getImageKey());
        return item;
    }

    private BeneficiaryRequest toRequest(Map<String, AttributeValue> item) {
        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId(readString(item, "requestId"));
        request.setBeneficiaryId(readString(item, "beneficiaryId"));
        request.setItemType(readString(item, "itemType"));
        request.setQuantity(Integer.parseInt(item.get("quantity").n()));
        request.setDeliveryLocation(readString(item, "deliveryLocation"));
        request.setUrgency(RequestUrgency.valueOf(readString(item, "urgency")));
        request.setStatus(BeneficiaryRequestStatus.valueOf(readString(item, "status")));
        request.setCreatedAt(readInstant(item, "createdAt"));
        request.setUpdatedAt(readInstant(item, "updatedAt"));
        request.setReviewedBy(readString(item, "reviewedBy"));
        request.setReviewedAt(readInstant(item, "reviewedAt"));
        request.setRejectionReason(readString(item, "rejectionReason"));
        request.setMatchedDonationId(readString(item, "matchedDonationId"));
        request.setFulfilledBy(readString(item, "fulfilledBy"));
        request.setFulfilledAt(readInstant(item, "fulfilledAt"));
        request.setImageKey(readString(item, "imageKey"));
        return request;
    }

    private void addString(Map<String, AttributeValue> item, String name, String value) {
        if (value != null) {
            item.put(name, stringValue(value));
        }
    }

    private void addInstant(Map<String, AttributeValue> item, String name, Instant value) {
        if (value != null) {
            item.put(name, stringValue(value.toString()));
        }
    }

    private Instant readInstant(Map<String, AttributeValue> item, String name) {
        String value = readString(item, name);
        return value == null ? null : Instant.parse(value);
    }

    private String readString(Map<String, AttributeValue> item, String name) {
        AttributeValue value = item.get(name);
        return value == null ? null : value.s();
    }

    private AttributeValue stringValue(String value) {
        return AttributeValue.builder().s(value).build();
    }

    private AttributeValue numberValue(int value) {
        return AttributeValue.builder().n(Integer.toString(value)).build();
    }
}
