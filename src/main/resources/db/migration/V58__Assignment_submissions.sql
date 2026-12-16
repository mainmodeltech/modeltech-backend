-- ─────────────────────────────────────────────────────────────────────────────
-- Lot T2 « travaux pratiques » : dépôts des apprenants.
-- Additif. Une ligne par (travail, apprenant) ; chaque dépôt (1er rendu, puis chaque reprise) est
-- conservé avec ses fichiers : l'historique ne s'efface jamais.
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE assignment_submissions (
    id          UUID        NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    lesson_id   UUID        NOT NULL REFERENCES course_lessons(id),
    learner_id  UUID        NOT NULL REFERENCES learners(id),
    status      VARCHAR(30) NOT NULL CHECK (status IN ('OPENED', 'SUBMITTED', 'CHANGES_REQUESTED', 'VALIDATED')),
    -- Première ouverture par l'apprenant : c'est elle qui fait partir le délai
    started_at  TIMESTAMP   NOT NULL,
    -- Échéance figée à l'ouverture (started_at + délai) : modifier le délai du travail ne touche pas les travaux déjà ouverts
    due_at      TIMESTAMP,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(255),
    updated_at  TIMESTAMP,
    updated_by  VARCHAR(255),
    is_deleted  BOOLEAN   NOT NULL DEFAULT FALSE,
    deleted_at  TIMESTAMP,
    deleted_by  VARCHAR(255),
    CONSTRAINT uq_assignment_submission UNIQUE (lesson_id, learner_id)
);
CREATE INDEX idx_assignment_submissions_learner ON assignment_submissions (learner_id);
CREATE INDEX idx_assignment_submissions_status  ON assignment_submissions (lesson_id, status);

-- Un dépôt : brouillon tant que submitted_at est nul, rendu ensuite
CREATE TABLE assignment_deposits (
    id            UUID      NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    submission_id UUID      NOT NULL REFERENCES assignment_submissions(id),
    number        INTEGER   NOT NULL CHECK (number >= 1),
    submitted_at  TIMESTAMP,
    -- Rendu après l'échéance (évalué au premier dépôt seulement : les reprises corrigent un travail déjà rendu)
    late          BOOLEAN   NOT NULL DEFAULT FALSE,
    note          VARCHAR(2000),
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(255),
    updated_at  TIMESTAMP,
    updated_by  VARCHAR(255),
    is_deleted  BOOLEAN   NOT NULL DEFAULT FALSE,
    deleted_at  TIMESTAMP,
    deleted_by  VARCHAR(255),
    CONSTRAINT uq_assignment_deposit UNIQUE (submission_id, number)
);

CREATE TABLE assignment_files (
    id          UUID         NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    deposit_id  UUID         NOT NULL REFERENCES assignment_deposits(id),
    name        VARCHAR(255) NOT NULL,
    size_bytes  BIGINT       NOT NULL,
    -- Clé aléatoire dans le stockage privé (dossier assignments/) : jamais d'adresse publique
    object_key  VARCHAR(512) NOT NULL,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    created_by  VARCHAR(255),
    updated_at  TIMESTAMP,
    updated_by  VARCHAR(255),
    is_deleted  BOOLEAN   NOT NULL DEFAULT FALSE,
    deleted_at  TIMESTAMP,
    deleted_by  VARCHAR(255)
);
CREATE INDEX idx_assignment_files_deposit ON assignment_files (deposit_id) WHERE is_deleted = FALSE;
