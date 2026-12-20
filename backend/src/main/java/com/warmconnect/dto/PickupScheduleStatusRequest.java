package com.warmconnect.dto;

import com.warmconnect.model.PickupScheduleStatus;
import jakarta.validation.constraints.NotNull;

public record PickupScheduleStatusRequest(
        @NotNull PickupScheduleStatus status) {
}
