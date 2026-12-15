package com.protectyou.claims.shared;

import com.protectyou.claims.shared.exception.CurrentAdjusterException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class CurrentAdjusterResolver {
    private final AdjusterRepository adjusterRepository;

    public CurrentAdjusterResolver(AdjusterRepository adjusterRepository) {
        this.adjusterRepository = adjusterRepository;
    }

    public Adjuster resolve(HttpServletRequest request) {
        String header = request.getHeader("X-Adjuster-Id");
        if (header == null || header.isBlank()) {
            throw new CurrentAdjusterException("Missing X-Adjuster-Id header");
        }

        UUID id;
        try {
            id = UUID.fromString(header);
        } catch (IllegalArgumentException exception) {
            throw new CurrentAdjusterException("Unknown X-Adjuster-Id");
        }

        return adjusterRepository.findById(id)
            .orElseThrow(() -> new CurrentAdjusterException("Unknown X-Adjuster-Id"));
    }
}
