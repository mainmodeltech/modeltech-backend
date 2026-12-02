-- ─────────────────────────────────────────────────────────────────────────────
-- Échéances de paiement : relances à J-7, J-2 et le jour J, puis suspension de l'accès après l'échéance.
-- Journal des e-mails d'échéance : un seul envoi par échéance et par étape (le balayage quotidien peut être rejoué sans doublon,
-- et une échéance dont la date est prolongée ne redéclenche pas une étape déjà envoyée).
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE payment_notice_log (
    id          UUID        NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    payment_id  UUID        NOT NULL REFERENCES payments(id),
    stage       VARCHAR(20) NOT NULL CHECK (stage IN ('J_MINUS_7', 'J_MINUS_2', 'DUE_DAY', 'OVERDUE', 'RESTORED')),
    sent_at     TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_payment_notice_stage UNIQUE (payment_id, stage)
);

CREATE INDEX idx_payment_notice_log_payment ON payment_notice_log (payment_id);
