-- ─────────────────────────────────────────────────────────────────────────────
-- Lot T5 « travaux pratiques » : option de la règle du certificat.
-- Additif. Désactivée par défaut : les formations existantes gardent leur règle (un travail obligatoire rendu compte comme terminé).
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE course_configs ADD COLUMN assignments_validated BOOLEAN NOT NULL DEFAULT FALSE;
