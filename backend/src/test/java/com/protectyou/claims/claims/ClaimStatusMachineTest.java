package com.protectyou.claims.claims;

import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.exception.IllegalTransitionException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimStatusMachineTest {
    private final ClaimStatusMachine machine = new ClaimStatusMachine();

    @Test
    void everyAllowedTransitionIsAccepted() {
        for (ClaimStatus from : ClaimStatus.values()) {
            for (ClaimStatus to : machine.allowedTransitions(from)) {
                assertThatCode(() -> machine.requireTransition(from, to)).doesNotThrowAnyException();
            }
        }
    }

    @Test
    void severalIllegalTransitionsAreRejectedWithAllowedTransitions() {
        assertIllegal(ClaimStatus.NEW, ClaimStatus.APPROVED);
        assertIllegal(ClaimStatus.UNDER_REVIEW, ClaimStatus.CLOSED);
        assertIllegal(ClaimStatus.APPROVED, ClaimStatus.REJECTED);
        assertIllegal(ClaimStatus.CLOSED, ClaimStatus.UNDER_REVIEW);
        assertIllegal(ClaimStatus.REOPENED, ClaimStatus.CLOSED);
    }

    @Test
    void terminalAndReopenPaths() {
        assertThatCode(() -> machine.requireTransition(ClaimStatus.APPROVED, ClaimStatus.SETTLED)).doesNotThrowAnyException();
        assertThatCode(() -> machine.requireTransition(ClaimStatus.SETTLED, ClaimStatus.CLOSED)).doesNotThrowAnyException();
        assertThatCode(() -> machine.requireTransition(ClaimStatus.REJECTED, ClaimStatus.REOPENED)).doesNotThrowAnyException();
        assertThatCode(() -> machine.requireTransition(ClaimStatus.CLOSED, ClaimStatus.REOPENED)).doesNotThrowAnyException();
        assertThatCode(() -> machine.requireTransition(ClaimStatus.REOPENED, ClaimStatus.UNDER_REVIEW)).doesNotThrowAnyException();
    }

    private void assertIllegal(ClaimStatus from, ClaimStatus to) {
        assertThatThrownBy(() -> machine.requireTransition(from, to))
            .isInstanceOf(IllegalTransitionException.class)
            .extracting("allowedTransitions")
            .isNotNull();
    }
}
