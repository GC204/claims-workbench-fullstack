INSERT INTO adjuster (id, name) VALUES
    ('00000000-0000-4000-8000-000000000001', 'Alex Morgan'),
    ('00000000-0000-4000-8000-000000000002', 'Jordan Lee'),
    ('00000000-0000-4000-8000-000000000003', 'Samira Patel');

INSERT INTO claimant (id, name, contact)
SELECT
    md5('claimant-' || i)::uuid,
    'Claimant ' || i,
    'claimant' || i || '@example.com'
FROM generate_series(1, 40) AS i;

INSERT INTO policy (id, coverage_limit, deductible, currency, effective_from, effective_to)
SELECT
    md5('policy-' || i)::uuid,
    (i * 1000)::NUMERIC(19,4),
    (CASE WHEN i % 4 = 0 THEN 500 ELSE 250 END)::NUMERIC(19,4),
    CASE WHEN i % 10 = 0 THEN 'GBP' WHEN i % 7 = 0 THEN 'EUR' ELSE 'USD' END,
    DATE '2024-01-01',
    DATE '2027-12-31'
FROM generate_series(1, 40) AS i;

INSERT INTO claim (
    id, type, market, status, loss_date, reported_date,
    assigned_adjuster_id, reserve_amount, currency, version, claimant_id, policy_id
)
SELECT
    md5('claim-' || i)::uuid,
    CASE WHEN i % 2 = 0 THEN 'MOTOR' ELSE 'PROPERTY' END,
    CASE i % 3 WHEN 0 THEN 'US' WHEN 1 THEN 'UK' ELSE 'EU' END,
    CASE i % 10
        WHEN 0 THEN 'NEW'
        WHEN 1 THEN 'UNDER_REVIEW'
        WHEN 2 THEN 'AWAITING_REPAIRER'
        WHEN 3 THEN 'APPROVED'
        WHEN 4 THEN 'SETTLED'
        WHEN 5 THEN 'REJECTED'
        WHEN 6 THEN 'CLOSED'
        WHEN 7 THEN 'REOPENED'
        WHEN 8 THEN 'UNDER_REVIEW'
        ELSE 'NEW'
    END,
    make_date(2025, 6, ((i % 28) + 1)),
    CASE WHEN i % 10 = 2
        THEN TIMESTAMPTZ '2025-06-01 09:00:00+00'
        ELSE make_timestamptz(2026, 10, ((i % 28) + 1), 9, 0, 0, 'UTC')
    END,
    CASE i % 3
        WHEN 0 THEN '00000000-0000-4000-8000-000000000001'::uuid
        WHEN 1 THEN '00000000-0000-4000-8000-000000000002'::uuid
        ELSE '00000000-0000-4000-8000-000000000003'::uuid
    END,
    CASE
        WHEN i % 10 IN (5, 6) THEN (i * 250)::NUMERIC(19,4)
        WHEN i % 10 = 7 THEN 0::NUMERIC(19,4)
        ELSE (i * 1250)::NUMERIC(19,4)
    END,
    CASE WHEN i % 10 = 0 THEN 'GBP' WHEN i % 7 = 0 THEN 'EUR' ELSE 'USD' END,
    1 + (i % 5),
    md5('claimant-' || i)::uuid,
    md5('policy-' || i)::uuid
FROM generate_series(1, 40) AS i;

INSERT INTO payment (id, claim_id, amount, status, currency, created_at, paid_at)
SELECT
    md5('payment-paid-' || i)::uuid,
    md5('claim-' || i)::uuid,
    CASE
        WHEN i % 10 IN (5, 6) THEN (i * 250)::NUMERIC(19,4)
        WHEN i % 10 = 7 THEN 0::NUMERIC(19,4)
        ELSE (i * 300)::NUMERIC(19,4)
    END,
    'PAID',
    CASE WHEN i % 10 = 0 THEN 'GBP' WHEN i % 7 = 0 THEN 'EUR' ELSE 'USD' END,
    TIMESTAMPTZ '2026-11-01 10:00:00+00',
    TIMESTAMPTZ '2026-11-02 10:00:00+00'
FROM generate_series(1, 40) AS i
WHERE i % 10 NOT IN (7);

INSERT INTO payment (id, claim_id, amount, status, currency, created_at, paid_at)
SELECT
    md5('payment-pending-' || i)::uuid,
    md5('claim-' || i)::uuid,
    (i * 100)::NUMERIC(19,4),
    'PENDING',
    CASE WHEN i % 10 = 0 THEN 'GBP' WHEN i % 7 = 0 THEN 'EUR' ELSE 'USD' END,
    TIMESTAMPTZ '2026-11-10 10:00:00+00',
    NULL
FROM generate_series(1, 40) AS i
WHERE i % 10 NOT IN (5, 6, 7);

INSERT INTO claim_event (id, claim_id, event_type, payload, occurred_at, actor_adjuster_id)
SELECT
    md5('event-' || i)::uuid,
    md5('claim-' || i)::uuid,
    'CLAIM_SEEDED',
    jsonb_build_object('source', 'seed', 'claim_id', md5('claim-' || i)::text),
    TIMESTAMPTZ '2026-11-15 12:00:00+00',
    CASE i % 3
        WHEN 0 THEN '00000000-0000-4000-8000-000000000001'::uuid
        WHEN 1 THEN '00000000-0000-4000-8000-000000000002'::uuid
        ELSE '00000000-0000-4000-8000-000000000003'::uuid
    END
FROM generate_series(1, 40) AS i;

INSERT INTO document (
    id, claim_id, name, content_type, size_bytes, storage_path,
    uploaded_at, uploaded_by_adjuster_id
)
SELECT
    md5('document-' || i)::uuid,
    md5('claim-' || i)::uuid,
    'claim-document-' || i || '.pdf',
    'application/pdf',
    (102400 + i)::BIGINT,
    '/claims/' || i || '/claim-document-' || i || '.pdf',
    TIMESTAMPTZ '2026-11-12 12:00:00+00',
    CASE i % 3
        WHEN 0 THEN '00000000-0000-4000-8000-000000000001'::uuid
        WHEN 1 THEN '00000000-0000-4000-8000-000000000002'::uuid
        ELSE '00000000-0000-4000-8000-000000000003'::uuid
    END
FROM generate_series(1, 12) AS i;

INSERT INTO repairer_message (
    id, claim_id, recipient, body, status, created_at, sent_at, failure_reason, attempt_count
)
SELECT
    md5('message-' || i)::uuid,
    md5('claim-' || i)::uuid,
    'repairer' || i || '@example.com',
    'Please provide an update for claim ' || i,
    CASE WHEN i % 8 = 0 THEN 'FAILED' WHEN i % 5 = 0 THEN 'SENT' ELSE 'QUEUED' END,
    TIMESTAMPTZ '2026-11-20 10:00:00+00',
    CASE WHEN i % 5 = 0 THEN TIMESTAMPTZ '2026-11-20 10:05:00+00' ELSE NULL END,
    CASE WHEN i % 8 = 0 THEN 'Temporary delivery failure' ELSE NULL END,
    CASE WHEN i % 8 = 0 THEN 3 ELSE CASE WHEN i % 5 = 0 THEN 1 ELSE 0 END
END
FROM generate_series(1, 12) AS i;

INSERT INTO outbox_message (
    id, aggregate_type, aggregate_id, event_type, payload, status,
    created_at, published_at, next_attempt_at, last_error, attempt_count
)
SELECT
    md5('outbox-' || i)::uuid,
    'REPAIRER_MESSAGE',
    md5('message-' || i)::uuid,
    'REPAIRER_MESSAGE_CREATED',
    jsonb_build_object('messageId', md5('message-' || i)::text),
    CASE WHEN i % 8 = 0 THEN 'FAILED' WHEN i % 5 = 0 THEN 'SENT' ELSE 'QUEUED' END,
    TIMESTAMPTZ '2026-11-20 10:00:00+00',
    CASE WHEN i % 5 = 0 THEN TIMESTAMPTZ '2026-11-20 10:05:00+00' ELSE NULL END,
    CASE WHEN i % 8 = 0 THEN TIMESTAMPTZ '2026-11-21 10:00:00+00'
         ELSE TIMESTAMPTZ '2026-11-20 10:01:00+00' END,
    CASE WHEN i % 8 = 0 THEN 'Temporary delivery failure' ELSE NULL END,
    CASE WHEN i % 8 = 0 THEN 3 ELSE CASE WHEN i % 5 = 0 THEN 1 ELSE 0 END
END
FROM generate_series(1, 12) AS i;
