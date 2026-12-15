package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.exception.ForbiddenException;
import com.protectyou.claims.shared.exception.NotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class ClaimQueryService {
    private final ClaimRepository claimRepository;
    private final ClaimEventRepository claimEventRepository;
    private final ClaimFinancialsMapper financialsMapper;

    public ClaimQueryService(
        ClaimRepository claimRepository,
        ClaimEventRepository claimEventRepository,
        ClaimFinancialsMapper financialsMapper
    ) {
        this.claimRepository = claimRepository;
        this.claimEventRepository = claimEventRepository;
        this.financialsMapper = financialsMapper;
    }

    @Transactional(readOnly = true)
    public ClaimDtos.ClaimDetailDto getClaim(UUID claimId, Adjuster currentAdjuster) {
        Claim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new NotFoundException("Claim not found"));
        requireOwned(claim, currentAdjuster);

        ClaimDtos.AdjusterDto assigned = claim.getAssignedAdjuster() == null
            ? null
            : new ClaimDtos.AdjusterDto(
                claim.getAssignedAdjuster().getId(),
                claim.getAssignedAdjuster().getName()
            );

        ClaimDtos.ClaimDto claimDto = new ClaimDtos.ClaimDto(
            claim.getId(),
            claim.getType(),
            claim.getMarket(),
            claim.getStatus(),
            claim.getLossDate().toString(),
            claim.getReportedDate(),
            assigned,
            decimal(claim.getReserveAmount()),
            claim.getCurrency(),
            claim.getVersion()
        );

        ClaimDtos.ClaimantDto claimantDto = new ClaimDtos.ClaimantDto(
            claim.getClaimant().getId(),
            claim.getClaimant().getName(),
            claim.getClaimant().getContact()
        );

        var policy = claim.getPolicy();
        ClaimDtos.PolicyDto policyDto = new ClaimDtos.PolicyDto(
            policy.getId(),
            decimal(policy.getCoverageLimit()),
            decimal(policy.getDeductible()),
            policy.getCurrency(),
            policy.getEffectiveFrom().toString(),
            policy.getEffectiveTo().toString()
        );

        ClaimDtos.ClaimFinancialsDto financialsDto = financialsMapper.map(claim);

        ClaimStatusMachine statusMachine = new ClaimStatusMachine();
        return new ClaimDtos.ClaimDetailDto(
            claimDto,
            claimantDto,
            policyDto,
            financialsDto,
            statusMachine.allowedTransitions(claim.getStatus())
        );
    }

    @Transactional(readOnly = true)
    public ClaimDtos.ClaimEventPage getEvents(
        UUID claimId,
        Adjuster currentAdjuster,
        int page,
        int size
    ) {
        Claim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new NotFoundException("Claim not found"));
        requireOwned(claim, currentAdjuster);

        Page<ClaimEvent> events = claimEventRepository.findByClaimIdOrderByOccurredAtDesc(
            claimId,
            PageRequest.of(page, size)
        );
        var items = events.getContent().stream()
            .map(event -> new ClaimDtos.ClaimEventDto(
                event.getId(),
                event.getClaim().getId(),
                event.getEventType(),
                event.getPayload(),
                event.getOccurredAt(),
                event.getActorAdjuster() == null ? null : event.getActorAdjuster().getId()
            ))
            .toList();

        return new ClaimDtos.ClaimEventPage(
            items,
            new ClaimDtos.PageMetadata(
                events.getNumber(),
                events.getSize(),
                events.getTotalElements(),
                events.getTotalPages()
            )
        );
    }

    private void requireOwned(Claim claim, Adjuster currentAdjuster) {
        if (claim.getAssignedAdjuster() == null
            || !claim.getAssignedAdjuster().getId().equals(currentAdjuster.getId())) {
            throw new ForbiddenException("The claim belongs to another adjuster");
        }
    }

    public static String decimal(BigDecimal value) {
        BigDecimal normalized = value == null ? BigDecimal.ZERO : value.stripTrailingZeros();
        return normalized.scale() < 0
            ? normalized.setScale(0).toPlainString()
            : normalized.toPlainString();
    }
}
