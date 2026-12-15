INSERT INTO claim_event (id, claim_id, event_type, payload, occurred_at, actor_adjuster_id)
SELECT
    md5('awaiting-entry-' || i)::uuid,
    md5('claim-' || i)::uuid,
    'CLAIM_STATUS_CHANGED',
    jsonb_build_object('from', 'UNDER_REVIEW', 'to', 'AWAITING_REPAIRER'),
    CURRENT_TIMESTAMP - make_interval(days => 4 + (i % 7)),
    CASE i % 3
        WHEN 0 THEN '00000000-0000-4000-8000-000000000001'::uuid
        WHEN 1 THEN '00000000-0000-4000-8000-000000000002'::uuid
        ELSE '00000000-0000-4000-8000-000000000003'::uuid
    END
FROM generate_series(1, 40) AS i
WHERE i % 10 = 2;
