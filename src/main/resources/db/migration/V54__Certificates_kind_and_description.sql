-- ─────────────────────────────────────────────────────────────────────────────
-- Certificat : nature du document, texte libre et mention d'honneur.
--   kind        REUSSITE (défaut, comportement historique) | PARTICIPATION | COACHING : titre et phrase imprimés
--   description texte libre qui remplace la phrase automatique (utile pour un coaching sur mesure)
--   honors      ajoute « avec honneurs et félicitations » à la phrase d'introduction
-- Les certificats existants restent des certificats de réussite, sans texte libre ni mention.
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE certificates ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'REUSSITE';
ALTER TABLE certificates ADD COLUMN description VARCHAR(400);
ALTER TABLE certificates ADD COLUMN honors BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE certificates ADD CONSTRAINT certificates_kind_check CHECK (kind IN ('REUSSITE', 'PARTICIPATION', 'COACHING'));
