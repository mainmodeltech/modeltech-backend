-- Corrections des travaux à rendre (lot T3) : décision + commentaire, sans note, en ajout seul (l'historique se garde).
-- Un retour porte sur un dépôt précis : après une reprise, le nouveau dépôt a son propre retour.
CREATE TABLE assignment_feedback (
    id           UUID         NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    deposit_id   UUID         NOT NULL REFERENCES assignment_deposits(id),
    decision     VARCHAR(30)  NOT NULL,
    message      TEXT,
    author_name  VARCHAR(255) NOT NULL,
    author_role  VARCHAR(100) NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(255),
    updated_at  TIMESTAMP,
    updated_by  VARCHAR(255),
    is_deleted  BOOLEAN   NOT NULL DEFAULT FALSE,
    deleted_at  TIMESTAMP,
    deleted_by  VARCHAR(255),
    CONSTRAINT chk_assignment_feedback_decision CHECK (decision IN ('VALIDATED', 'CHANGES_REQUESTED')),
    -- Demander une reprise sans dire quoi corriger n'aide personne
    CONSTRAINT chk_assignment_feedback_message CHECK (decision = 'VALIDATED' OR (message IS NOT NULL AND length(btrim(message)) > 0))
);
CREATE INDEX idx_assignment_feedback_deposit ON assignment_feedback (deposit_id) WHERE is_deleted = FALSE;

