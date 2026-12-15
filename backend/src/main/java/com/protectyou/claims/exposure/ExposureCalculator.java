package com.protectyou.claims.exposure;

import com.protectyou.claims.claims.Payment;
import com.protectyou.claims.shared.enums.PaymentStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class ExposureCalculator {
    public Exposure calculate(BigDecimal reserve, BigDecimal coverageLimit, List<Payment> payments) {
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
