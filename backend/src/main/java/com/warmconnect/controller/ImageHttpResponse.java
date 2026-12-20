package com.warmconnect.controller;

import com.warmconnect.service.image.StoredImage;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

final class ImageHttpResponse {

    private ImageHttpResponse() {
    }

    static ResponseEntity<byte[]> from(StoredImage image) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(image.bytes());
    }
}
