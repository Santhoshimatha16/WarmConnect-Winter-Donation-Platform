package com.warmconnect.service.image;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BeneficiaryRequestImageService {

    private final BeneficiaryRequestRepository requestRepository;
    private final ImageStorageService imageStorage;
    private final ImageValidator imageValidator;

    public BeneficiaryRequestImageService(
            BeneficiaryRequestRepository requestRepository,
            ImageStorageService imageStorage,
            ImageValidator imageValidator) {
        this.requestRepository = requestRepository;
        this.imageStorage = imageStorage;
        this.imageValidator = imageValidator;
    }

    public ImageUploadResponse upload(
            String requestId,
            String beneficiaryId,
            MultipartFile file) {
        BeneficiaryRequest request = requireRequest(requestId);
        if (!beneficiaryId.equals(request.getBeneficiaryId())) {
            throw notFound();
        }
        if (request.getImageKey() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This request already has an image.");
        }

        ValidatedImage image = imageValidator.validate(file);
        String key = imageStorage.store("beneficiary-requests", image);
        boolean attached;
        try {
            attached = requestRepository.attachImage(requestId, beneficiaryId, key).isPresent();
        } catch (RuntimeException exception) {
            deleteQuietly(key);
            throw exception;
        }
        if (!attached) {
            deleteQuietly(key);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This request changed or already has an image.");
        }
        return new ImageUploadResponse(true);
    }

    private void deleteQuietly(String key) {
        try {
            imageStorage.delete(key);
        } catch (RuntimeException ignored) {
            // Best-effort cleanup so the primary failure is preserved.
        }
    }

    public StoredImage getImage(
            String requestId,
            String userId,
            boolean isAdmin) {
        BeneficiaryRequest request = requireRequest(requestId);
        if (!isAdmin && !userId.equals(request.getBeneficiaryId())) {
            throw notFound();
        }
        if (request.getImageKey() == null) {
            throw notFound();
        }
        return imageStorage.load(request.getImageKey());
    }

    private BeneficiaryRequest requireRequest(String requestId) {
        return requestRepository.findById(requestId).orElseThrow(this::notFound);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Beneficiary request image not found.");
    }
}
