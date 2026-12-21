-- V12__support_delivery_person_blocks.sql
-- Audit log and idempotency tracking for support block/unblock actions on delivery persons

CREATE TABLE internal.delivery_person_block_events (
    id BIGSERIAL PRIMARY KEY,
    delivery_person_id BIGINT NOT NULL REFERENCES internal.delivery_persons(id) ON DELETE CASCADE,
    action VARCHAR(16) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    actor VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_delivery_person_block_idempotency UNIQUE (delivery_person_id, action, idempotency_key)
);

CREATE INDEX idx_delivery_person_block_events_person_created
    ON internal.delivery_person_block_events (delivery_person_id, created_at DESC);
