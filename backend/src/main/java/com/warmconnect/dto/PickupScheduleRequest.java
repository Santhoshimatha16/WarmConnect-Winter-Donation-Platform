package com.warmconnect.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record PickupScheduleRequest(
        @NotNull
        @Future
        OffsetDateTime scheduledAt) {

    @AssertTrue(message = "scheduledAt must be aligned to a whole minute")
    public boolean isMinuteAligned() {
        return scheduledAt == null
                || (scheduledAt.getSecond() == 0 && scheduledAt.getNano() == 0);
    }
}
