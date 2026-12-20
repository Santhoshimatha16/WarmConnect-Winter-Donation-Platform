package com.warmconnect.service.image;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Profile("local")
public class InMemoryImageStorageService implements ImageStorageService {

    private final ConcurrentHashMap<String, StoredImage> images = new ConcurrentHashMap<>();

    @Override
    public String store(String category, ValidatedImage image) {
        String key = category + "/" + UUID.randomUUID() + "."
                + ImageValidator.extensionFor(image.contentType());
        images.put(key, new StoredImage(image.bytes().clone(), image.contentType()));
        return key;
    }

    @Override
    public StoredImage load(String key) {
        StoredImage image = images.get(key);
        if (image == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found.");
        }
        return new StoredImage(image.bytes().clone(), image.contentType());
    }

    @Override
    public void delete(String key) {
        images.remove(key);
    }
}
