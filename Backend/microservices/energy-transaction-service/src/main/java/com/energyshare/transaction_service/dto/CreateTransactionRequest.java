package com.energyshare.transaction_service.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateTransactionRequest(
        @NotBlank String reservationId
) {
}