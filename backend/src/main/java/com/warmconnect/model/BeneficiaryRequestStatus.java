package com.warmconnect.model;

public enum BeneficiaryRequestStatus {
    PENDING,
    APPROVED,
    REJECTED,
    FULFILLED,
    CANCELLED;

    public boolean canTransitionTo(BeneficiaryRequestStatus target) {
        if (target == null || target == this) {
            return false;
        }
        return switch (this) {
            case PENDING -> target == APPROVED || target == REJECTED || target == CANCELLED;
            case APPROVED -> target == FULFILLED || target == CANCELLED;
            case REJECTED, FULFILLED, CANCELLED -> false;
        };
    }
}
