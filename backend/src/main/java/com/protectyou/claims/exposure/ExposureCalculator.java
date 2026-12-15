package com.protectyou.claims.exposure;

import com.protectyou.claims.claims.Payment;
import com.protectyou.claims.shared.enums.PaymentStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Currency;

@Service
public class ExposureCalculator {
    public Exposure calculate(
        String currency,
        BigDecimal reserve,
        BigDecimal coverageLimit,
        List<Payment> payments
    ) {
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("Exposure currency is required");
        }
        Currency.getInstance(currency);
        if (payments.stream().anyMatch(payment -> !currency.equals(payment.getCurrency()))) {
            throw new IllegalArgumentException("Exposure cannot include payments in another currency");
        }

        BigDecimal paid = payments.stream()
            .filter(payment -> payment.getStatus() == PaymentStatus.PAID)
            .map(Payment::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal pending = payments.stream()
            .filter(payment -> payment.getStatus() == PaymentStatus.PENDING)
            .map(Payment::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal outstandingReserve = reserve.subtract(paid).max(BigDecimal.ZERO);
        BigDecimal policyHeadroom = coverageLimit.subtract(paid).subtract(outstandingReserve);

        return new Exposure(
            paid,
            outstandingReserve,
            pending,
            coverageLimit,
            policyHeadroom,
            policyHeadroom.compareTo(BigDecimal.ZERO) < 0
        );
    }
}
