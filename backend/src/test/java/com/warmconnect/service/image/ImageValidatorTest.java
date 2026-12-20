package com.warmconnect.service.image;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImageValidatorTest {

    private final ImageValidator validator = new ImageValidator();

    @Test
    void acceptsMatchingSupportedImageSignature() {
        byte[] png = {
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A
        };
        ValidatedImage image = validator.validate(
                new MockMultipartFile("image", "image.png", "image/png", png));
        assertEquals("image/png", image.contentType());
        assertEquals(png.length, image.bytes().length);
    }

    @Test
    void acceptsJpegAndWebpSignaturesWithoutUsingSubmittedFilenames() {
        ValidatedImage jpeg = validator.validate(new MockMultipartFile(
                "image", "misleading.txt", "image/jpeg",
                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}));
        ValidatedImage webp = validator.validate(new MockMultipartFile(
                "image", "also-misleading.jpg", "image/webp",
                new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'}));
        assertEquals("image/jpeg", jpeg.contentType());
        assertEquals("image/webp", webp.contentType());
    }

    @Test
    void rejectsUnsupportedContentTypeAndMismatchedSignature() {
        ResponseStatusException unsupported = assertThrows(
                ResponseStatusException.class,
                () -> validator.validate(new MockMultipartFile(
                        "image", "image.gif", "image/gif", new byte[] {1, 2, 3})));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, unsupported.getStatusCode());

        ResponseStatusException mismatched = assertThrows(
                ResponseStatusException.class,
                () -> validator.validate(new MockMultipartFile(
                        "image", "image.png", "image/png", new byte[] {1, 2, 3})));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, mismatched.getStatusCode());
    }

    @Test
    void rejectsFilesOverFiveMegabytes() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> validator.validate(new MockMultipartFile(
                        "image",
                        "large.png",
                        "image/png",
                        new byte[(int) ImageValidator.MAX_IMAGE_SIZE_BYTES + 1])));
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, exception.getStatusCode());
    }
}
