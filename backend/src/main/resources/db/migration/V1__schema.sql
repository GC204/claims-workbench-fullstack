CREATE TABLE adjuster (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL
);

CREATE TABLE claimant (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    contact VARCHAR(255)
);

CREATE TABLE policy (
    id UUID PRIMARY KEY,
    coverage_limit NUMERIC(19,4) NOT NULL,
    deductible NUMERIC(19,4) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NOT NULL,
    CONSTRAINT policy_id_currency_unique UNIQUE (id, currency),
    CONSTRAINT policy_money_nonnegative CHECK (coverage_limit >= 0 AND deductible >= 0),
    CONSTRAINT policy_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT policy_effective_dates CHECK (effective_to >= effective_from)
);

CREATE TABLE claim (
    id UUID PRIMARY KEY,
    type VARCHAR(20) NOT NULL,
    market VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL,
    loss_date DATE NOT NULL,
    reported_date TIMESTAMPTZ NOT NULL,
    assigned_adjuster_id UUID REFERENCES adjuster(id),
    reserve_amount NUMERIC(19,4) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    claimant_id UUID NOT NULL REFERENCES claimant(id),
    policy_id UUID NOT NULL,
    CONSTRAINT claim_id_currency_unique UNIQUE (id, currency),
    CONSTRAINT claim_policy_currency_fk FOREIGN KEY (policy_id, currency)
        REFERENCES policy(id, currency),
    CONSTRAINT claim_type_check CHECK (type IN ('MOTOR','PROPERTY')),
    CONSTRAINT claim_status_check CHECK (status IN ('NEW','UNDER_REVIEW','AWAITING_REPAIRER','APPROVED','SETTLED','REJECTED','CLOSED','REOPENED')),
    CONSTRAINT claim_currency_format CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT claim_reserve_nonnegative CHECK (reserve_amount >= 0),
    CONSTRAINT claim_version_positive CHECK (version >= 1)
);

CREATE TABLE payment (
    id UUID PRIMARY KEY,
    claim_id UUID NOT NULL,
    amount NUMERIC(19,4) NOT NULL,
    status VARCHAR(20) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    paid_at TIMESTAMPTZ,
    CONSTRAINT payment_claim_currency_fk FOREIGN KEY (claim_id, currency)
        REFERENCES claim(id, currency),
    CONSTRAINT payment_status_check CHECK (status IN ('PENDING','PAID','CANCELLED')),
    CONSTRAINT payment_paid_at_check CHECK ((status = 'PAID') = (paid_at IS NOT NULL)),
    CONSTRAINT payment_amount_positive CHECK (amount > 0),
    CONSTRAINT payment_currency_format CHECK (currency ~ '^[A-Z]{3}$')
);

CREATE TABLE claim_event (
    id UUID PRIMARY KEY,
    claim_id UUID NOT NULL REFERENCES claim(id),
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    actor_adjuster_id UUID REFERENCES adjuster(id)
);

CREATE TABLE document (
    id UUID PRIMARY KEY,
    claim_id UUID NOT NULL REFERENCES claim(id),
    name VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    storage_path TEXT NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL,
    uploaded_by_adjuster_id UUID NOT NULL REFERENCES adjuster(id),
    CONSTRAINT document_size_nonnegative CHECK (size_bytes >= 0)
);

CREATE TABLE repairer_message (
    id UUID PRIMARY KEY,
    claim_id UUID NOT NULL REFERENCES claim(id),
    recipient VARCHAR(255) NOT NULL,
    body TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    failure_reason TEXT,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT repairer_message_status_check CHECK (status IN ('QUEUED','SENT','FAILED')),
    CONSTRAINT repairer_message_attempt_nonnegative CHECK (attempt_count >= 0)
);

CREATE TABLE outbox_message (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ,
    last_error TEXT,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT outbox_status_check CHECK (status IN ('QUEUED','SENT','FAILED')),
    CONSTRAINT outbox_attempt_nonnegative CHECK (attempt_count >= 0)
);

CREATE TABLE idempotency_record (
    id UUID PRIMARY KEY,
    adjuster_id UUID NOT NULL REFERENCES adjuster(id),
    key VARCHAR(128) NOT NULL,
    endpoint VARCHAR(255) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    response_status INTEGER NOT NULL,
    response_body JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT idempotency_unique UNIQUE (adjuster_id, key, endpoint)
);

CREATE INDEX idx_claim_assigned_adjuster ON claim(assigned_adjuster_id);
CREATE INDEX idx_claim_status ON claim(status);
CREATE INDEX idx_claim_market ON claim(market);
CREATE INDEX idx_claim_currency ON claim(currency);
CREATE INDEX idx_claim_assigned_status ON claim(assigned_adjuster_id, status);
CREATE INDEX idx_claim_assigned_reported ON claim(assigned_adjuster_id, reported_date DESC);
CREATE INDEX idx_payment_claim_status ON payment(claim_id, status);
CREATE INDEX idx_claim_event_claim ON claim_event(claim_id, occurred_at);
CREATE INDEX idx_document_claim ON document(claim_id);
CREATE INDEX idx_repairer_message_claim ON repairer_message(claim_id);
CREATE INDEX idx_outbox_polling ON outbox_message(status, next_attempt_at, created_at);

CREATE FUNCTION prevent_claim_event_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'claim_event rows are append-only';
END;
$$;

CREATE TRIGGER claim_event_append_only
BEFORE UPDATE OR DELETE ON claim_event
FOR EACH ROW
EXECUTE FUNCTION prevent_claim_event_mutation();
