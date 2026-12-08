-- ─────────────────────────────────────────────────────────────────────────────
-- Certificat saisi à la main : adresse e-mail du destinataire et date du dernier envoi.
--   recipient_email  adresse à laquelle envoyer le certificat quand il n'y a pas de compte apprenant
--                    (facultative ; jamais exposée par la vérification publique)
--   last_emailed_at  dernier envoi demandé (« Envoyer » devient « Renvoyer ») ; le résultat de la
--                    remise reste dans email_logs, que le nettoyage automatique purge au bout d'un moment
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE certificates ADD COLUMN recipient_email VARCHAR(255);
ALTER TABLE certificates ADD COLUMN last_emailed_at TIMESTAMP;
