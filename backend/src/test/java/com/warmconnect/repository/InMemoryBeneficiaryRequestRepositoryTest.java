package com.warmconnect.repository;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.model.RequestUrgency;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryBeneficiaryRequestRepositoryTest {

    @Test
    void onlyOneApprovedRequestCanReserveAnAvailableDonation() throws Exception {
        InMemoryDonationRepository donations = new InMemoryDonationRepository();
        InMemoryBeneficiaryRequestRepository requests =
                new InMemoryBeneficiaryRequestRepository(donations);
        Donation donation = donation("donation-1");
        donations.save(donation);
        requests.save(request("request-1", "beneficiary-1"));
        requests.save(request("request-2", "beneficiary-2"));
        requests.approve("request-1", "admin-1", Instant.now());
        requests.approve("request-2", "admin-1", Instant.now());

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                await(start);
                return requests.matchDonation(
                        "request-1", "donation-1", "BLANKET", 2, Instant.now());
            });
            var second = executor.submit(() -> {
                await(start);
                return requests.matchDonation(
                        "request-2", "donation-1", "BLANKET", 2, Instant.now());
            });
            start.countDown();
            int successfulMatches = (first.get().isPresent() ? 1 : 0)
                    + (second.get().isPresent() ? 1 : 0);

            assertEquals(1, successfulMatches);
        }

        assertTrue(donation.getMatchedRequestId() != null);
        long requestsWithMatch = List.of(
                        requests.findById("request-1").orElseThrow(),
                        requests.findById("request-2").orElseThrow())
                .stream()
                .filter(request -> request.getMatchedDonationId() != null)
                .count();
        assertEquals(1, requestsWithMatch);
    }

    @Test
    void fulfillmentIsRecordedOnlyForTheMatchingApprovedRequest() {
        InMemoryDonationRepository donations = new InMemoryDonationRepository();
        InMemoryBeneficiaryRequestRepository requests =
                new InMemoryBeneficiaryRequestRepository(donations);
        donations.save(donation("donation-2"));
        requests.save(request("request-3", "beneficiary-3"));
        requests.approve("request-3", "admin-1", Instant.now());
        requests.matchDonation("request-3", "donation-2", "BLANKET", 2, Instant.now());

        assertTrue(requests.fulfill(
                "request-3", "donation-2", "admin-1", Instant.now()).isPresent());
        assertEquals(BeneficiaryRequestStatus.FULFILLED,
                requests.findById("request-3").orElseThrow().getStatus());
    }

    private static Donation donation(String id) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setItemType("BLANKET");
        donation.setQuantity(5);
        donation.setStatus("AVAILABLE");
        return donation;
    }

    private static BeneficiaryRequest request(String id, String beneficiaryId) {
        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId(id);
        request.setBeneficiaryId(beneficiaryId);
        request.setItemType("BLANKET");
        request.setQuantity(2);
        request.setDeliveryLocation("North");
        request.setUrgency(RequestUrgency.HIGH);
        request.setStatus(BeneficiaryRequestStatus.PENDING);
        request.setCreatedAt(Instant.now());
        request.setUpdatedAt(Instant.now());
        return request;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}
