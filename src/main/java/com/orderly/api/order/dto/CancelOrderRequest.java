package com.orderly.api.order.dto;

import com.orderly.api.order.entity.CancellationReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CancelOrderRequest(
        @NotNull(message = "Cancellation reason is required")
        CancellationReason reason,

        @Size(max = 500, message = "Cancellation comment must not exceed 500 characters")
        String comment
) {
}
