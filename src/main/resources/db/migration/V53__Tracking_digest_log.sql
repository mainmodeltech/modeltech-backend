-- ─────────────────────────────────────────────────────────────────────────────
-- Suivi des apprenants (lot S3) : rapport hebdomadaire envoyé à l'administration.
-- Une ligne par semaine envoyée : la clé primaire garantit qu'un redémarrage ou deux instances
-- n'envoient jamais deux fois le même rapport.
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE tracking_digest_log (
    week_start DATE      PRIMARY KEY,
    sent_at    TIMESTAMP NOT NULL,
    recipients INTEGER   NOT NULL DEFAULT 0
);
