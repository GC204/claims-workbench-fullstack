package com.protectyou.claims.exposure;

import com.protectyou.claims.claims.Payment;
import com.protectyou.claims.shared.enums.PaymentStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExposureCalculatorTest {
    private final ExposureCalculator calculator = new ExposureCalculator();

    @Test
    void zeroExposure() {
        Exposure exposure = calculator.calculate(
            "USD",
            BigDecimal.ZERO,
            BigDecimal.valueOf(1000),
            List.of()
        );
        assertThat(exposure.paid()).isEqualByComparingTo("0");
        assertThat(exposure.outstandingReserve()).isEqualByComparingTo("0");
        assertThat(exposure.committed()).isEqualByComparingTo("0");
        assertThat(exposure.breach()).isFalse();
    }

    @Test
    void overpaidReserveAndBreach() {
        Exposure exposure = calculator.calculate(
            "USD",
            BigDecimal.valueOf(500),
            BigDecimal.valueOf(1000),
            List.of(payment(PaymentStatus.PAID, "600"), payment(PaymentStatus.PENDING, "100"))
        );
        assertThat(exposure.paid()).isEqualByComparingTo("600");
        assertThat(exposure.outstandingReserve()).isEqualByComparingTo("0");
        assertThat(exposure.committed()).isEqualByComparingTo("100");
        assertThat(exposure.policyHeadroom()).isEqualByComparingTo("400");
        assertThat(exposure.breach()).isFalse();
    }

    @Test
    void exactLimitAndBreachedLimit() {
        Exposure exact = calculator.calculate(
            "USD",
            BigDecimal.valueOf(1000),
            BigDecimal.valueOf(1000),
            List.of(payment(PaymentStatus.PAID, "500"))
        );
        assertThat(exact.policyHeadroom()).isEqualByComparingTo("0");
        assertThat(exact.breach()).isFalse();

        Exposure breach = calculator.calculate(
            "USD",
            BigDecimal.valueOf(1200),
            BigDecimal.valueOf(1000),
            List.of(payment(PaymentStatus.PAID, "200"))
        );
        assertThat(breach.policyHeadroom()).isEqualByComparingTo("-200");
        assertThat(breach.breach()).isTrue();
    }

    @Test
    void cancelledPaymentsIgnoredAndPendingSubset() {
        Exposure exposure = calculator.calculate(
            "USD",
            BigDecimal.valueOf(1000),
            BigDecimal.valueOf(1500),
            List.of(
                payment(PaymentStatus.PAID, "200"),
                payment(PaymentStatus.PENDING, "300"),
                payment(PaymentStatus.CANCELLED, "999")
            )
        );
        assertThat(exposure.paid()).isEqualByComparingTo("200");
        assertThat(exposure.outstandingReserve()).isEqualByComparingTo("800");
        assertThat(exposure.committed()).isEqualByComparingTo("300");
        assertThat(exposure.policyHeadroom()).isEqualByComparingTo("500");
        assertThat(exposure.breach()).isFalse();
    }

    @Test
    void rejectsPaymentsInAnotherCurrency() {
        assertThatThrownBy(() -> calculator.calculate(
            "USD",
            BigDecimal.valueOf(1000),
            BigDecimal.valueOf(1500),
            List.of(payment(PaymentStatus.PAID, "100", "EUR"))
        )).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Exposure cannot include payments in another currency");
    }

    private Payment payment(PaymentStatus status, String amount) {
        return payment(status, amount, "USD");
    }

    private Payment payment(PaymentStatus status, String amount, String currency) {
        Payment payment = mock(Payment.class);
        when(payment.getStatus()).thenReturn(status);
        when(payment.getAmount()).thenReturn(new BigDecimal(amount));
        when(payment.getCurrency()).thenReturn(currency);
        return payment;
    }
}
