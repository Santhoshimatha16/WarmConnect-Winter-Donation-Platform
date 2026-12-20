package com.warmconnect.service.image;

import com.warmconnect.model.Donation;
import com.warmconnect.repository.DonationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DonationImageService {

    private final DonationRepository donationRepository;
    private final ImageStorageService imageStorage;
    private final ImageValidator imageValidator;

    public DonationImageService(
            DonationRepository donationRepository,
            ImageStorageService imageStorage,
            ImageValidator imageValidator) {
        this.donationRepository = donationRepository;
        this.imageStorage = imageStorage;
        this.imageValidator = imageValidator;
    }

    public ImageUploadResponse upload(
            String donationId,
            String userId,
            boolean isAdmin,
            MultipartFile file) {
        Donation donation = requireDonation(donationId);
        if (!isAdmin && !userId.equals(donation.getDonorId())) {
            throw notFound();
        }
        if (donation.getImageKey() != null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This donation already has an image.");
        }

        ValidatedImage image = imageValidator.validate(file);
        String key = imageStorage.store("donations", image);
        boolean attached;
        try {
            attached = donationRepository.attachImage(
                    donationId, isAdmin ? null : userId, key).isPresent();
        } catch (RuntimeException exception) {
            deleteQuietly(key);
            throw exception;
        }
        if (!attached) {
            deleteQuietly(key);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This donation changed or already has an image.");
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
            String donationId,
            String userId,
            boolean isAdmin,
            boolean isVolunteer) {
        Donation donation = requireDonation(donationId);
        boolean isOwner = userId.equals(donation.getDonorId());
        boolean assignedVolunteer = isVolunteer && userId.equals(donation.getVolunteerId());
        if (!isAdmin && !isOwner && !assignedVolunteer) {
            throw notFound();
        }
        if (donation.getImageKey() == null) {
            throw notFound();
        }
        return imageStorage.load(donation.getImageKey());
    }

    private Donation requireDonation(String donationId) {
        return donationRepository.findById(donationId).orElseThrow(this::notFound);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation image not found.");
    }
}
