package com.warmconnect.service.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.util.UUID;

@Service
@Profile("!local")
public class S3ImageStorageService implements ImageStorageService {

    private final S3Client s3Client;
    private final String bucketName;

    public S3ImageStorageService(
            S3Client s3Client,
            @Value("${aws.s3.bucket-name:}") String bucketName) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
    }

    @Override
    public String store(String category, ValidatedImage image) {
        String key = category + "/" + UUID.randomUUID() + "."
                + ImageValidator.extensionFor(image.contentType());
        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(requireBucket())
                            .key(key)
                            .contentType(image.contentType())
                            .serverSideEncryption(ServerSideEncryption.AES256)
                            .build(),
                    RequestBody.fromBytes(image.bytes()));
        } catch (S3Exception exception) {
            throw storageFailure(exception);
        } catch (SdkClientException exception) {
            throw storageFailure(exception);
        }
        return key;
    }

    @Override
    public StoredImage load(String key) {
        try {
            ResponseBytes<GetObjectResponse> response = s3Client.getObjectAsBytes(
                    GetObjectRequest.builder()
                            .bucket(requireBucket())
                            .key(key)
                            .build());
            String contentType = ImageValidator.normalizeContentType(
                    response.response().contentType());
            if (!ImageValidator.isAllowedContentType(contentType)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Stored image has an unsupported content type.");
            }
            return new StoredImage(response.asByteArray(), contentType);
        } catch (S3Exception exception) {
            throw storageFailure(exception);
        } catch (SdkClientException exception) {
            throw storageFailure(exception);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(requireBucket())
                    .key(key)
                    .build());
        } catch (S3Exception exception) {
            throw storageFailure(exception);
        } catch (SdkClientException exception) {
            throw storageFailure(exception);
        }
    }

    private String requireBucket() {
        if (bucketName.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Image storage is not configured.");
        }
        return bucketName;
    }

    private ResponseStatusException storageFailure(RuntimeException exception) {
        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "The image storage request failed.",
                exception);
    }
}
