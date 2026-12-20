package com.warmconnect.service.image;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

@Service
@Profile("local")
public class LocalFileImageStorageService implements ImageStorageService {

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "jpg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp");
    private final Path storageRoot;

    public LocalFileImageStorageService(
            @Value("${warmconnect.local.storage-directory:./data/warmconnect-images}")
            String storageDirectory) {
        this.storageRoot = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    @Override
    public String store(String category, ValidatedImage image) {
        String key = category + "/" + UUID.randomUUID() + "."
                + ImageValidator.extensionFor(image.contentType());
        Path destination = resolve(key);
        Path temporaryFile = null;
        try {
            Files.createDirectories(destination.getParent());
            temporaryFile = Files.createTempFile(
                    destination.getParent(), ".warmconnect-", ".tmp");
            Files.write(temporaryFile, image.bytes());
            try {
                Files.move(
                        temporaryFile,
                        destination,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryFile, destination);
            }
        } catch (IOException exception) {
            if (temporaryFile != null) {
                try {
                    Files.deleteIfExists(temporaryFile);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw new IllegalStateException("Could not store local image", exception);
        }
        return key;
    }

    @Override
    public StoredImage load(String key) {
        String extension = Path.of(key).getFileName().toString();
        int separator = extension.lastIndexOf('.');
        String contentType = separator < 0
                ? null
                : CONTENT_TYPES.get(extension.substring(separator + 1));
        if (contentType == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found.");
        }
        try {
            return new StoredImage(Files.readAllBytes(resolve(key)), contentType);
        } catch (java.nio.file.NoSuchFileException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found.");
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read local image", exception);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not delete local image", exception);
        }
    }

    private Path resolve(String key) {
        Path resolved = storageRoot.resolve(key).normalize();
        if (!resolved.startsWith(storageRoot) || resolved.equals(storageRoot)) {
            throw new IllegalArgumentException("Invalid local image key");
        }
        return resolved;
    }
}
