-- ─────────────────────────────────────────────────────────────────────────────
-- Certificats saisis à la main : un certificat peut être délivré à une personne qui n'est pas dans la base
-- (cohorte terminée avant la mise en place du suivi, formation dispensée hors plateforme…).
-- Un tel certificat n'est lié ni à un compte apprenant ni à une formation du catalogue : tout ce qui est imprimé
-- (nom, formation, durée, période, compétences, formateur) est saisi, puis figé comme pour les autres certificats.
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE certificates ALTER COLUMN learner_id DROP NOT NULL;
ALTER TABLE certificates ALTER COLUMN bootcamp_id DROP NOT NULL;

ALTER TABLE certificates ADD COLUMN manual_entry BOOLEAN NOT NULL DEFAULT FALSE;

-- Période de la formation, imprimée sur le certificat et affichée sur la page de vérification
ALTER TABLE certificates ADD COLUMN period_start DATE;
ALTER TABLE certificates ADD COLUMN period_end DATE;

-- La période est complète ou absente, et ne remonte pas le temps
ALTER TABLE certificates ADD CONSTRAINT certificates_period_check CHECK (
    (period_start IS NULL AND period_end IS NULL)
    OR (period_start IS NOT NULL AND period_end IS NOT NULL AND period_end >= period_start));

-- Seul un certificat saisi à la main peut ne pas avoir d'apprenant ni de formation
ALTER TABLE certificates ADD CONSTRAINT certificates_link_check CHECK (
    manual_entry OR (learner_id IS NOT NULL AND bootcamp_id IS NOT NULL));
