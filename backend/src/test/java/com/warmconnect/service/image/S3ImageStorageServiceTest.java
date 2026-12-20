package com.warmconnect.service.image;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class S3ImageStorageServiceTest {

    @Test
    void storesWithPrivateServerGeneratedKeyAndSseS3() {
        S3Client s3Client = mock(S3Client.class);
        S3ImageStorageService storage = new S3ImageStorageService(s3Client, "warmconnect-private");
        ValidatedImage image = new ValidatedImage(
                new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A},
                "image/png");

        String key = storage.store("donations", image);

        assertTrue(key.matches("donations/[0-9a-f-]{36}\\.png"));
        ArgumentCaptor<PutObjectRequest> requestCaptor =
                ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(requestCaptor.capture(), any(RequestBody.class));
        PutObjectRequest request = requestCaptor.getValue();
        assertEquals("warmconnect-private", request.bucket());
        assertEquals(key, request.key());
        assertEquals("image/png", request.contentType());
        assertEquals(ServerSideEncryption.AES256, request.serverSideEncryption());
    }

    @Test
    void mapsS3UploadFailureToAnExplicitStorageError() {
        S3Client s3Client = mock(S3Client.class);
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("S3 unavailable").build());
        S3ImageStorageService storage = new S3ImageStorageService(s3Client, "bucket");
        ValidatedImage image = new ValidatedImage(new byte[] {1}, "image/png");

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> storage.store("donations", image));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void loadsNormalizedContentTypeAndRejectsUnsupportedStoredType() {
        S3Client s3Client = mock(S3Client.class);
        byte[] bytes = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(
                        GetObjectResponse.builder().contentType("image/png; charset=binary").build(),
                        bytes));
        S3ImageStorageService storage = new S3ImageStorageService(s3Client, "bucket");

        StoredImage stored = storage.load("donations/test.png");
        assertEquals("image/png", stored.contentType());

        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(
                        GetObjectResponse.builder().contentType("image/svg+xml").build(),
                        bytes));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> storage.load("donations/evil.svg"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void blankBucketReturnsServiceUnavailable() {
        S3Client s3Client = mock(S3Client.class);
        S3ImageStorageService storage = new S3ImageStorageService(s3Client, "   ");
        ValidatedImage image = new ValidatedImage(new byte[] {1}, "image/png");

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> storage.store("donations", image));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }
}
