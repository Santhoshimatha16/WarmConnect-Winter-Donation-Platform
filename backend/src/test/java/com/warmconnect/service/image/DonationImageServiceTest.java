package com.warmconnect.service.image;

import com.warmconnect.model.Donation;
import com.warmconnect.repository.DonationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class DonationImageServiceTest {

    @Test
    void storageFailureDoesNotPersistAnImageReference() {
        DonationRepository repository = mock(DonationRepository.class);
        ImageStorageService storage = mock(ImageStorageService.class);
        ImageValidator validator = new ImageValidator();
        Donation donation = new Donation();
        donation.setDonationId("donation-1");
        donation.setDonorId("donor-1");
        when(repository.findById("donation-1")).thenReturn(Optional.of(donation));
        when(storage.store(anyString(), any()))
                .thenThrow(new IllegalStateException("storage unavailable"));
        DonationImageService service = new DonationImageService(repository, storage, validator);
        MockMultipartFile image = new MockMultipartFile(
                "image",
                "image.png",
                "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        assertThrows(IllegalStateException.class,
                () -> service.upload("donation-1", "donor-1", false, image));
        verify(repository, never()).attachImage(anyString(), any(), anyString());
    }

    @Test
    void repositoryFailureDeletesStoredObjectWithoutMaskingOriginalException() {
        DonationRepository repository = mock(DonationRepository.class);
        ImageStorageService storage = mock(ImageStorageService.class);
        ImageValidator validator = new ImageValidator();
        Donation donation = new Donation();
        donation.setDonationId("donation-1");
        donation.setDonorId("donor-1");
        when(repository.findById("donation-1")).thenReturn(Optional.of(donation));
        when(storage.store(anyString(), any())).thenReturn("donations/temp.png");
        when(repository.attachImage("donation-1", "donor-1", "donations/temp.png"))
                .thenThrow(new IllegalStateException("db down"));
        doThrow(new RuntimeException("delete failed")).when(storage).delete("donations/temp.png");
        DonationImageService service = new DonationImageService(repository, storage, validator);
        MockMultipartFile image = new MockMultipartFile(
                "image",
                "image.png",
                "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> service.upload("donation-1", "donor-1", false, image));
        assertEquals("db down", thrown.getMessage());
        verify(storage).delete("donations/temp.png");
    }

    @Test
    void attachConflictDeletesStoredObjectAndReturnsConflictEvenIfCleanupFails() {
        DonationRepository repository = mock(DonationRepository.class);
        ImageStorageService storage = mock(ImageStorageService.class);
        ImageValidator validator = new ImageValidator();
        Donation donation = new Donation();
        donation.setDonationId("donation-1");
        donation.setDonorId("donor-1");
        when(repository.findById("donation-1")).thenReturn(Optional.of(donation));
        when(storage.store(anyString(), any())).thenReturn("donations/temp.png");
        when(repository.attachImage("donation-1", "donor-1", "donations/temp.png"))
                .thenReturn(Optional.empty());
        doThrow(new RuntimeException("delete failed")).when(storage).delete("donations/temp.png");
        DonationImageService service = new DonationImageService(repository, storage, validator);
        MockMultipartFile image = new MockMultipartFile(
                "image",
                "image.png",
                "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        ResponseStatusException thrown = assertThrows(
                ResponseStatusException.class,
                () -> service.upload("donation-1", "donor-1", false, image));
        assertEquals(HttpStatus.CONFLICT, thrown.getStatusCode());
        verify(storage).delete("donations/temp.png");
    }
}
