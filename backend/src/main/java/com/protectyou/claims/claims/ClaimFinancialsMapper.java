package com.protectyou.claims.claims;

import com.protectyou.claims.exposure.Exposure;
import com.protectyou.claims.exposure.ExposureCalculator;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ClaimFinancialsMapper {
    private final PaymentRepository paymentRepository;
    private final ExposureCalculator exposureCalculator;

    public ClaimFinancialsMapper(
        PaymentRepository paymentRepository,
        ExposureCalculator exposureCalculator
    ) {
        this.paymentRepository = paymentRepository;
        this.exposureCalculator = exposureCalculator;
    }

    public ClaimDtos.ClaimFinancialsDto map(Claim claim) {
        return map(claim, paymentRepository.findByClaimId(claim.getId()));
    }

    public ClaimDtos.ClaimFinancialsDto map(Claim claim, List<Payment> payments) {
        Exposure exposure = exposureCalculator.calculate(
            claim.getCurrency(),
            claim.getReserveAmount(),
            claim.getPolicy().getCoverageLimit(),
            payments
        );
        ClaimDtos.ExposureDto exposureDto = new ClaimDtos.ExposureDto(
            ClaimQueryService.decimal(exposure.paid()),
            ClaimQueryService.decimal(exposure.outstandingReserve()),
            ClaimQueryService.decimal(exposure.committed()),
            ClaimQueryService.decimal(exposure.coverageLimit()),
            ClaimQueryService.decimal(exposure.policyHeadroom()),
            exposure.breach()
        );
        return new ClaimDtos.ClaimFinancialsDto(
            exposureDto,
            ClaimQueryService.decimal(claim.getReserveAmount()),
            claim.getCurrency(),
            claim.getVersion()
        );
    }

    public ClaimDtos.PaymentDto map(Payment payment) {
        return new ClaimDtos.PaymentDto(
            payment.getId(),
            payment.getClaim().getId(),
            ClaimQueryService.decimal(payment.getAmount()),
            payment.getCurrency(),
            payment.getStatus(),
            payment.getCreatedAt(),
            payment.getPaidAt()
        );
    }

    public List<ClaimDtos.PaymentDto> mapPayments(List<Payment> payments) {
        return payments.stream().map(this::map).toList();
    }
}
