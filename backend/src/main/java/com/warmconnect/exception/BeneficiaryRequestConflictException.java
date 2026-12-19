package com.warmconnect.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class BeneficiaryRequestConflictException extends RuntimeException {

    public BeneficiaryRequestConflictException(String message) {
        super(message);
    }
}
