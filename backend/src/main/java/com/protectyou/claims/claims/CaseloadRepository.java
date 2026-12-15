package com.protectyou.claims.claims;

import com.protectyou.claims.shared.enums.ClaimStatus;
import com.protectyou.claims.shared.enums.ClaimType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Repository
public class CaseloadRepository {
    private final NamedParameterJdbcTemplate jdbcTemplate;

    public CaseloadRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public CaseloadDtos.CaseloadPage query(
        UUID adjusterId,
        CaseloadQuery query,
        CaseloadProperties properties
    ) {
        MapSqlParameterSource params = baseParams(adjusterId, query);
        params.addValue("reportedAgedDays", properties.reportedAgedDays());
        params.addValue("awaitingAgedDays", properties.awaitingRepairerAgedDays());
        params.addValue("offset", (long) query.page() * query.size());
        params.addValue("limit", query.size());

        String base = caseloadCte();
        String filters = filterSql(query);
        String order = sortSql(query.sort());
        String itemsSql = base + filters + """
            SELECT id, type, market, status, reported_date, claimant_name,
                   reserve_amount, currency, version,
                   days_since_reported, awaiting_repairer_age,
                   paid, committed, outstanding_reserve, coverage_limit,
                   policy_headroom, breach
            FROM filtered
            """ + order + "\nLIMIT :limit OFFSET :offset";

        List<CaseloadDtos.CaseloadItem> items = jdbcTemplate.query(
            itemsSql,
            params,
            (rs, rowNum) -> new CaseloadDtos.CaseloadItem(
                rs.getObject("id", UUID.class),
                ClaimType.valueOf(rs.getString("type")),
                rs.getString("market"),
                ClaimStatus.valueOf(rs.getString("status")),
                rs.getObject("reported_date", OffsetDateTime.class).toString(),
                rs.getString("claimant_name"),
                decimal(rs.getBigDecimal("reserve_amount")),
                rs.getString("currency"),
                new CaseloadDtos.SlaFlags(
                    rs.getInt("days_since_reported"),
                    rs.getInt("awaiting_repairer_age"),
                    rs.getBoolean("breach")
                ),
                new CaseloadDtos.Exposure(
                    decimal(rs.getBigDecimal("paid")),
                    decimal(rs.getBigDecimal("outstanding_reserve")),
                    decimal(rs.getBigDecimal("committed")),
                    decimal(rs.getBigDecimal("coverage_limit")),
                    decimal(rs.getBigDecimal("policy_headroom")),
                    rs.getBoolean("breach")
                ),
                rs.getLong("version")
            )
        );

        long total = jdbcTemplate.queryForObject(
            base + filters + "SELECT count(*) FROM filtered",
            params,
            Long.class
        );

        String totalsSql = base + filters + """
            SELECT currency,
                   sum(outstanding_reserve) AS outstanding_reserve,
                   sum(committed) AS committed,
                   sum(paid) AS paid,
                   sum(CASE WHEN breach THEN 1 ELSE 0 END) AS breach_count
            FROM filtered
            GROUP BY currency
            ORDER BY currency
            """;
        List<CaseloadDtos.CurrencyTotal> totals = jdbcTemplate.query(
            totalsSql,
            params,
            (rs, rowNum) -> new CaseloadDtos.CurrencyTotal(
                rs.getString("currency"),
                decimal(rs.getBigDecimal("outstanding_reserve")),
                decimal(rs.getBigDecimal("committed")),
                decimal(rs.getBigDecimal("paid")),
                rs.getInt("breach_count")
            )
        );

        int totalPages = total == 0
            ? 0
            : (int) ((total + query.size() - 1) / query.size());
        return new CaseloadDtos.CaseloadPage(
            items,
            totals,
            new CaseloadDtos.PageMetadata(
                query.page(),
                query.size(),
                total,
                totalPages
            )
        );
    }

    public String fingerprint(
        UUID adjusterId,
        CaseloadQuery query,
        CaseloadProperties properties
    ) {
        MapSqlParameterSource params = baseParams(adjusterId, query);
        params.addValue("reportedAgedDays", properties.reportedAgedDays());
        params.addValue("awaitingAgedDays", properties.awaitingRepairerAgedDays());
        String base = caseloadCte();
        String sql = base + filterSql(query) + """
            SELECT count(*) AS total_count,
                   coalesce(max(version),0) AS max_version,
                   md5(coalesce(
                       jsonb_agg(
                           jsonb_build_array(
                               id, type, market, status, reported_date, claimant_name,
                               reserve_amount, currency, version,
                               days_since_reported, awaiting_repairer_age,
                               paid, committed, outstanding_reserve, coverage_limit,
                               policy_headroom, breach
                           ) ORDER BY id
                       )::text,
                       '[]'
                   )) AS state_hash
            FROM filtered
            """;
        MapRow row = jdbcTemplate.queryForObject(
            sql,
            params,
            (rs, rowNum) -> new MapRow(
                rs.getLong("total_count"),
                rs.getLong("max_version"),
                rs.getString("state_hash")
            )
        );
        String raw = adjusterId + "|" + query.status() + "|" + query.market()
            + "|" + query.type() + "|" + query.currency() + "|" + query.flag()
            + "|" + query.sort() + "|" + query.page() + "|" + query.size()
            + "|" + row.maxVersion() + "|" + row.totalCount() + "|" + row.stateHash();
        return "\"" + sha256(raw) + "\"";
    }

    private MapSqlParameterSource baseParams(UUID adjusterId, CaseloadQuery query) {
        MapSqlParameterSource params = new MapSqlParameterSource()
            .addValue("adjusterId", adjusterId);
        if (query.market() != null) params.addValue("market", query.market());
        if (query.status() != null) params.addValue("status", query.status().name());
        if (query.type() != null) params.addValue("type", query.type().name());
        if (query.currency() != null) params.addValue("currency", query.currency());
        return params;
    }

    private String caseloadCte() {
        return """
            WITH payment_totals AS (
                SELECT claim_id,
                       coalesce(sum(amount) FILTER (WHERE status='PAID'),0) AS paid,
                       coalesce(sum(amount) FILTER (WHERE status='PENDING'),0) AS committed
                FROM payment
                GROUP BY claim_id
            ),
            awaiting_entries AS (
                SELECT claim_id,
                       max(occurred_at) FILTER (
                           WHERE payload->>'to'='AWAITING_REPAIRER'
                       ) AS entered_at
                FROM claim_event
                GROUP BY claim_id
            ),
            calculated AS (
                SELECT c.id, c.type, c.market, c.status, c.loss_date,
                       c.reported_date, c.reserve_amount, c.currency, c.version,
                       cl.name AS claimant_name, p.coverage_limit,
                       coalesce(pt.paid,0) AS paid,
                       coalesce(pt.committed,0) AS committed,
                       greatest(c.reserve_amount-coalesce(pt.paid,0),0) AS outstanding_reserve,
                       p.coverage_limit-coalesce(pt.paid,0)
                           - greatest(c.reserve_amount-coalesce(pt.paid,0),0) AS policy_headroom,
                       (p.coverage_limit-coalesce(pt.paid,0)
                           - greatest(c.reserve_amount-coalesce(pt.paid,0),0)) < 0 AS breach,
                       greatest(floor(extract(epoch from (current_timestamp-c.reported_date))/86400)::int,0)
                           AS days_since_reported,
                       CASE WHEN c.status='AWAITING_REPAIRER'
                            THEN greatest(floor(extract(epoch from (
                                current_timestamp-coalesce(ae.entered_at,c.reported_date)
                            ))/86400)::int,0)
                            ELSE 0 END AS awaiting_repairer_age
                FROM claim c
                JOIN claimant cl ON cl.id=c.claimant_id
                JOIN policy p ON p.id=c.policy_id AND p.currency=c.currency
                LEFT JOIN payment_totals pt ON pt.claim_id=c.id
                LEFT JOIN awaiting_entries ae ON ae.claim_id=c.id
                WHERE c.assigned_adjuster_id=:adjusterId
            ),
            filtered AS (
                SELECT *,
                       count(*) OVER () AS total_elements
                FROM calculated
                WHERE 1=1
            """;
    }

    private String filterSql(CaseloadQuery query) {
        List<String> clauses = new ArrayList<>();
        if (query.status() != null) clauses.add(" AND status=:status");
        if (query.market() != null) clauses.add(" AND market=:market");
        if (query.type() != null) clauses.add(" AND type=:type");
        if (query.currency() != null) clauses.add(" AND currency=:currency");
        if ("EXPOSURE_BREACH".equals(query.flag())) clauses.add(" AND breach=true");
        if ("AWAITING_REPAIRER_AGED".equals(query.flag())) {
            clauses.add(" AND awaiting_repairer_age>=:awaitingAgedDays");
        }
        if ("REPORTED_AGED".equals(query.flag())) {
            clauses.add(" AND days_since_reported>=:reportedAgedDays");
        }
        return "\n" + String.join("\n", clauses) + "\n)\n";
    }

    private String sortSql(String sort) {
        return switch (sort) {
            case "reported_date_asc" -> "ORDER BY reported_date ASC, id ASC";
            case "exposure_desc" -> "ORDER BY outstanding_reserve DESC, id ASC";
            case "awaiting_repairer_age_desc" -> "ORDER BY awaiting_repairer_age DESC, id ASC";
            default -> "ORDER BY reported_date DESC, id ASC";
        };
    }

    private String decimal(BigDecimal value) {
        if (value == null) return "0";
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0
            ? normalized.setScale(0).toPlainString()
            : normalized.toPlainString();
    }

    private String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record MapRow(long totalCount, long maxVersion, String stateHash) {
    }
}
