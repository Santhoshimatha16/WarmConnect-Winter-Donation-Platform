package com.warmconnect.controller;

import com.warmconnect.exception.VolunteerConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice(assignableTypes = {
        VolunteerController.class,
        AdminVolunteerController.class,
        DonationController.class
})
public class VolunteerExceptionHandler {

    @ExceptionHandler(VolunteerConflictException.class)
    public ResponseEntity<Map<String, String>> conflict(
            VolunteerConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", exception.getMessage()));
    }
}
