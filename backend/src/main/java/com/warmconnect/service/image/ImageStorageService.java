package com.warmconnect.service.image;

public interface ImageStorageService {

    String store(String category, ValidatedImage image);

    StoredImage load(String key);

    void delete(String key);
}
