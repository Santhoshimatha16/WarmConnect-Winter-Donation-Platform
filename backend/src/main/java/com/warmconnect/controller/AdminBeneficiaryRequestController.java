package com.warmconnect.controller;

import com.warmconnect.dto.BeneficiaryRequestRejection;
import com.warmconnect.dto.BeneficiaryRequestResponse;
import com.warmconnect.dto.DonationMatchCandidate;
import com.warmconnect.dto.DonationMatchRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.service.BeneficiaryRequestService;
import com.warmconnect.service.NotificationService;
import com.warmconnect.service.image.BeneficiaryRequestImageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/beneficiary-requests")
public class AdminBeneficiaryRequestController {

    private final BeneficiaryRequestService requestService;
    private final BeneficiaryRequestImageService imageService;
    private final NotificationService notificationService;

    public AdminBeneficiaryRequestController(
            BeneficiaryRequestService requestService,
            BeneficiaryRequestImageService imageService,
            NotificationService notificationService) {
        this.requestService = requestService;
        this.imageService = imageService;
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<List<BeneficiaryRequestResponse>> list(
            @RequestParam(required = false) BeneficiaryRequestStatus status) {
        return ResponseEntity.ok(requestService.listRequests(status).stream()
                .map(BeneficiaryRequestResponse::from)
                .toList());
    }

    @PostMapping("/{requestId}/approve")
    public ResponseEntity<BeneficiaryRequestResponse> approve(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return requestService.approve(requestId, jwt.getSubject())
                .map(request -> {
                    notificationService.beneficiaryRequestApproved(request);
                    return BeneficiaryRequestResponse.from(request);
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/{requestId}/reject")
    public ResponseEntity<BeneficiaryRequestResponse> reject(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId,
            @Valid @RequestBody BeneficiaryRequestRejection rejection) {
        return requestService.reject(requestId, jwt.getSubject(), rejection.reason())
                .map(request -> {
                    notificationService.beneficiaryRequestRejected(request);
                    return BeneficiaryRequestResponse.from(request);
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{requestId}/matches")
    public ResponseEntity<List<DonationMatchCandidate>> getMatches(
            @PathVariable String requestId) {
        return ResponseEntity.ok(requestService.getMatchingDonations(requestId));
    }

    @GetMapping("/{requestId}/image")
    public ResponseEntity<byte[]> getRequestImage(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return ImageHttpResponse.from(
                imageService.getImage(requestId, jwt.getSubject(), true));
    }

    @PutMapping("/{requestId}/match")
    public ResponseEntity<BeneficiaryRequestResponse> match(
            @PathVariable String requestId,
            @Valid @RequestBody DonationMatchRequest matchRequest) {
        return requestService.matchDonation(requestId, matchRequest.donationId())
                .map(request -> {
                    notificationService.donationMatched(request);
                    return BeneficiaryRequestResponse.from(request);
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/{requestId}/fulfill")
    public ResponseEntity<BeneficiaryRequestResponse> fulfill(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return requestService.fulfill(requestId, jwt.getSubject())
                .map(request -> {
                    notificationService.beneficiaryRequestFulfilled(request);
                    return BeneficiaryRequestResponse.from(request);
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
