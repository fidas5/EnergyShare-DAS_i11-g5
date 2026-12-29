package com.energyshare.transaction_service.dto;

import com.energyshare.transaction_service.domain.PaymentMethod;
import java.math.BigDecimal;
import java.time.Instant;

public record ReceiptResponse(
        String receiptNumber,
        Long transactionId,
        String reservationId,
        String buyerId,
        Long buyerHouseholdId,
        String sellerId,
        Long sellerHouseholdId,
        BigDecimal energyKwh,
        BigDecimal pricePerKwh,
        BigDecimal totalAmount,
        String paymentReference,
        PaymentMethod paymentMethod,
        Instant paidAt,
        Instant completedAt,
        Instant generatedAt
) {
}