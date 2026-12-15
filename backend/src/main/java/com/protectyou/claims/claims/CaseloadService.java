package com.protectyou.claims.claims;

import com.protectyou.claims.shared.Adjuster;
import com.protectyou.claims.shared.dto.ProblemDetails;
import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;
import com.protectyou.claims.shared.exception.BadRequestException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class CaseloadService {
    private final CaseloadRepository repository;
    private final CaseloadProperties properties;

    public CaseloadService(CaseloadRepository repository, CaseloadProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    public CaseloadDtos.CaseloadPage getCaseload(
        Adjuster adjuster,
        String status,
        String market,
        String type,
        String currency,
        String flag,
        String sort,
        Integer page,
        Integer size
    ) {
        CaseloadQuery query = validateAndCreate(
            status,
            market,
            type,
            currency,
            flag,
            sort,
            page,
            size
        );
        return repository.query(adjuster.getId(), query, properties);
    }

    public String fingerprint(
        Adjuster adjuster,
        String status,
        String market,
        String type,
        String currency,
        String flag,
        String sort,
        Integer page,
        Integer size
    ) {
        CaseloadQuery query = validateAndCreate(
            status,
            market,
            type,
            currency,
            flag,
            sort,
            page,
            size
        );
        return repository.fingerprint(adjuster.getId(), query, properties);
    }

    private CaseloadQuery validateAndCreate(
        String status,
        String market,
        String type,
        String currency,
        String flag,
        String sort,
        Integer page,
        Integer size
    ) {
        List<ProblemDetails.ProblemError> errors = new ArrayList<>();
        ClaimStatus claimStatus = null;
        ClaimType claimType = null;

        if (status != null) {
            try {
                claimStatus = ClaimStatus.valueOf(status);
            } catch (IllegalArgumentException exception) {
                errors.add(new ProblemDetails.ProblemError("status", "Invalid claim status"));
            }
        }
        if (type != null) {
            try {
                claimType = ClaimType.valueOf(type);
            } catch (IllegalArgumentException exception) {
                errors.add(new ProblemDetails.ProblemError("type", "Invalid claim type"));
            }
        }
        if (currency != null && !currency.matches("^[A-Z]{3}$")) {
            errors.add(new ProblemDetails.ProblemError(
                "currency",
                "Currency must be an uppercase ISO-4217 code"
            ));
        }

        Set<String> flags = Set.of(
            "EXPOSURE_BREACH",
            "AWAITING_REPAIRER_AGED",
            "REPORTED_AGED"
        );
        if (flag != null && !flags.contains(flag)) {
            errors.add(new ProblemDetails.ProblemError("flag", "Invalid caseload flag"));
        }
        Set<String> sorts = Set.of(
            "reported_date_desc",
            "reported_date_asc",
            "exposure_desc",
            "awaiting_repairer_age_desc"
        );
        if (sort != null && !sorts.contains(sort)) {
            errors.add(new ProblemDetails.ProblemError("sort", "Invalid caseload sort"));
        }

        int resolvedPage = page == null ? 0 : page;
        int resolvedSize = size == null ? 20 : size;
        if (resolvedPage < 0) {
            errors.add(new ProblemDetails.ProblemError("page", "Page must be zero or greater"));
        }
        if (resolvedSize < 1 || resolvedSize > 100) {
            errors.add(new ProblemDetails.ProblemError(
                "size",
                "Size must be between 1 and 100"
            ));
        }

        if (!errors.isEmpty()) {
            throw new BadRequestException("Invalid caseload query", errors);
        }
        return new CaseloadQuery(
            market,
            claimStatus,
            claimType,
            currency,
            flag,
            sort == null ? "reported_date_desc" : sort,
            resolvedPage,
            resolvedSize
        );
    }
}
