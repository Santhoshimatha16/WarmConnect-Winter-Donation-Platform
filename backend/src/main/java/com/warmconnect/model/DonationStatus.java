package com.warmconnect.model;

public enum DonationStatus {
    AVAILABLE,
    ASSIGNED,
    PICKED_UP,
    DISTRIBUTED,
    CANCELLED;

    public boolean canTransitionTo(DonationStatus target) {
        if (target == null || target == this) {
            return false;
        }

        return switch (this) {
            case AVAILABLE -> target == ASSIGNED || target == CANCELLED;
            case ASSIGNED -> target == PICKED_UP
                    || target == AVAILABLE
                    || target == CANCELLED;
            case PICKED_UP -> target == DISTRIBUTED;
            case DISTRIBUTED, CANCELLED -> false;
        };
    }

    public boolean canTransitionTo(
            DonationStatus target,
            String volunteerId,
            boolean clearVolunteerId) {
        if (!canTransitionTo(target)
                || !isVolunteerIdValidFor(target, volunteerId)) {
            return false;
        }

        boolean shouldClearVolunteerId =
                this == ASSIGNED && target == AVAILABLE;
        return clearVolunteerId == shouldClearVolunteerId;
    }

    public static boolean isVolunteerIdValidFor(
            DonationStatus target,
            String volunteerId) {
        if (target == null) {
            return false;
        }
        if (target == ASSIGNED) {
            return volunteerId != null && !volunteerId.isBlank();
        }
        return volunteerId == null;
    }
}
