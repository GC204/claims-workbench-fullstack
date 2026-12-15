package com.protectyou.claims.claims;

import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.exception.IllegalTransitionException;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ClaimStatusMachine {
    private final Map<ClaimStatus, Set<ClaimStatus>> allowed = new EnumMap<>(ClaimStatus.class);

    public ClaimStatusMachine() {
        allowed.put(ClaimStatus.NEW, Set.of(ClaimStatus.UNDER_REVIEW, ClaimStatus.REJECTED));
        allowed.put(ClaimStatus.UNDER_REVIEW, Set.of(
            ClaimStatus.AWAITING_REPAIRER,
            ClaimStatus.APPROVED,
            ClaimStatus.REJECTED
        ));
        allowed.put(ClaimStatus.AWAITING_REPAIRER, Set.of(
            ClaimStatus.UNDER_REVIEW,
            ClaimStatus.APPROVED
        ));
        allowed.put(ClaimStatus.APPROVED, Set.of(ClaimStatus.SETTLED));
        allowed.put(ClaimStatus.SETTLED, Set.of(ClaimStatus.CLOSED));
        allowed.put(ClaimStatus.REJECTED, Set.of(ClaimStatus.REOPENED));
        allowed.put(ClaimStatus.CLOSED, Set.of(ClaimStatus.REOPENED));
        allowed.put(ClaimStatus.REOPENED, Set.of(ClaimStatus.UNDER_REVIEW));
    }

    public void requireTransition(ClaimStatus from, ClaimStatus to) {
        Set<ClaimStatus> next = allowed.getOrDefault(from, Set.of());
        if (!next.contains(to)) {
            throw new IllegalTransitionException(
                "Illegal claim status transition",
                allowedTransitions(from)
            );
        }
    }

    public List<ClaimStatus> allowedTransitions(ClaimStatus from) {
        return allowed.getOrDefault(from, Set.of()).stream().sorted().toList();
    }
}
