-- ─────────────────────────────────────────────────────────────────────────────
-- Lot T1 « travaux pratiques » : nouveau type de leçon ASSIGNMENT (TP, exercice, pratique)
-- et ses réglages, portés par la leçon comme ceux du quiz.
-- Additif : aucune ligne existante n'est modifiée. Les dépôts des apprenants viendront dans
-- une migration suivante (lot T2).
-- ─────────────────────────────────────────────────────────────────────────────

-- Le type de leçon accepte ASSIGNMENT (la contrainte d'origine, posée en ligne par V23, s'appelle course_lessons_type_check)
ALTER TABLE course_lessons DROP CONSTRAINT IF EXISTS course_lessons_type_check;
ALTER TABLE course_lessons ADD CONSTRAINT course_lessons_type_check
    CHECK (type IN ('VIDEO', 'RESOURCE', 'LIVE', 'QUIZ', 'ASSIGNMENT'));

ALTER TABLE course_lessons
    ADD COLUMN assignment_kind       VARCHAR(20),
    -- Délai laissé à l'apprenant À PARTIR DE LA PREMIÈRE OUVERTURE du travail ; nul = sans échéance
    ADD COLUMN assignment_due_amount INTEGER,
    ADD COLUMN assignment_due_unit   VARCHAR(10),
    -- Obligatoire = à rendre pour ouvrir le module suivant ; facultatif = ne bloque jamais
    ADD COLUMN assignment_required   BOOLEAN NOT NULL DEFAULT FALSE;

-- Les réglages n'existent que sur une leçon ASSIGNMENT, et sont cohérents entre eux
ALTER TABLE course_lessons ADD CONSTRAINT chk_course_lessons_assignment CHECK (
    (type = 'ASSIGNMENT'
        AND assignment_kind IN ('TP', 'EXERCICE', 'PRATIQUE')
        AND ((assignment_due_amount IS NULL AND assignment_due_unit IS NULL)
          OR (assignment_due_amount > 0 AND assignment_due_unit IN ('HOURS', 'DAYS'))))
    OR
    (type <> 'ASSIGNMENT'
        AND assignment_kind IS NULL AND assignment_due_amount IS NULL
        AND assignment_due_unit IS NULL AND assignment_required = FALSE)
);
