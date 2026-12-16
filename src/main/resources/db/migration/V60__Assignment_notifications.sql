-- ─────────────────────────────────────────────────────────────────────────────
-- Lot T4 « travaux pratiques » : notifications.
-- Additif. Mémorise le rappel d'échéance déjà envoyé (un seul par travail) et le résumé quotidien déjà parti (un seul par jour).
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE assignment_submissions ADD COLUMN due_reminder_sent_at TIMESTAMP;

CREATE TABLE assignment_digest_log (
    day        DATE      NOT NULL PRIMARY KEY,
    sent_at    TIMESTAMP NOT NULL,
    recipients INTEGER   NOT NULL DEFAULT 0
);
