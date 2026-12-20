package com.warmconnect.controller;

import com.warmconnect.dto.BeneficiaryRequestCreateRequest;
import com.warmconnect.dto.BeneficiaryRequestResponse;
import com.warmconnect.service.BeneficiaryRequestService;
import com.warmconnect.service.NotificationService;
import com.warmconnect.service.image.BeneficiaryRequestImageService;
import com.warmconnect.service.image.ImageUploadResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/beneficiary/requests")
public class BeneficiaryRequestController {

    private final BeneficiaryRequestService requestService;
    private final BeneficiaryRequestImageService imageService;
    private final NotificationService notificationService;

    public BeneficiaryRequestController(
            BeneficiaryRequestService requestService,
            BeneficiaryRequestImageService imageService,
            NotificationService notificationService) {
        this.requestService = requestService;
        this.imageService = imageService;
        this.notificationService = notificationService;
    }

    @PostMapping
    public ResponseEntity<BeneficiaryRequestResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody BeneficiaryRequestCreateRequest request) {
        var created = requestService.create(jwt.getSubject(), request);
        notificationService.beneficiaryRequestSubmitted(created);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(BeneficiaryRequestResponse.from(created));
    }

    @GetMapping
    public ResponseEntity<List<BeneficiaryRequestResponse>> listOwn(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(requestService.getOwnRequests(jwt.getSubject()).stream()
                .map(BeneficiaryRequestResponse::from)
                .toList());
    }

    @GetMapping("/{requestId}")
    public ResponseEntity<BeneficiaryRequestResponse> getOwn(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return requestService.getOwnRequest(requestId, jwt.getSubject())
                .map(BeneficiaryRequestResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{requestId}/cancel")
    public ResponseEntity<BeneficiaryRequestResponse> cancelOwn(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return requestService.cancelOwnRequest(requestId, jwt.getSubject())
                .map(BeneficiaryRequestResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping(
            value = "/{requestId}/image",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageUploadResponse> uploadOwnImage(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId,
            @RequestPart("image") MultipartFile image) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(imageService.upload(requestId, jwt.getSubject(), image));
    }

    @GetMapping("/{requestId}/image")
    public ResponseEntity<byte[]> getOwnImage(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String requestId) {
        return ImageHttpResponse.from(
                imageService.getImage(requestId, jwt.getSubject(), false));
    }
}
