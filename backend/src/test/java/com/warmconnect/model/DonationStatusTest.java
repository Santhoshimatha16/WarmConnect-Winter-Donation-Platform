package com.warmconnect.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DonationStatusTest {

    @Test
    void allowsOnlyDesignedTransitions() {
        assertTrue(DonationStatus.AVAILABLE.canTransitionTo(DonationStatus.ASSIGNED));
        assertTrue(DonationStatus.AVAILABLE.canTransitionTo(DonationStatus.CANCELLED));
        assertTrue(DonationStatus.ASSIGNED.canTransitionTo(DonationStatus.PICKED_UP));
        assertTrue(DonationStatus.ASSIGNED.canTransitionTo(DonationStatus.AVAILABLE));
        assertTrue(DonationStatus.ASSIGNED.canTransitionTo(DonationStatus.CANCELLED));
        assertTrue(DonationStatus.PICKED_UP.canTransitionTo(DonationStatus.DISTRIBUTED));

        assertFalse(DonationStatus.AVAILABLE.canTransitionTo(DonationStatus.PICKED_UP));
        assertFalse(DonationStatus.AVAILABLE.canTransitionTo(DonationStatus.DISTRIBUTED));
        assertFalse(DonationStatus.PICKED_UP.canTransitionTo(DonationStatus.CANCELLED));
        assertFalse(DonationStatus.DISTRIBUTED.canTransitionTo(DonationStatus.AVAILABLE));
        assertFalse(DonationStatus.CANCELLED.canTransitionTo(DonationStatus.AVAILABLE));
        for (DonationStatus status : DonationStatus.values()) {
            assertFalse(status.canTransitionTo(status));
        }
    }
}
