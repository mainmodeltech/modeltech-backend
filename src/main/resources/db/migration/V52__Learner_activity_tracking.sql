-- ─────────────────────────────────────────────────────────────────────────────
-- Suivi des apprenants (lot S1) : instrumenter l'activité réelle.
--   * learners.last_seen_at        : dernier signe de vie (connexion, session rafraîchie, leçon, quiz) ;
--                                    last_login_at ne bouge qu'à une vraie connexion, donc ne dit rien d'un apprenant
--                                    qui reste connecté plusieurs jours.
--   * lesson_progress.completed_at : date de fin d'une leçon (courbes de progression, rythme).
--   * learner_activity_days        : un jour d'activité = une ligne (jours actifs, séries, courbes).
-- Additif ; les données existantes sont reprises au mieux (approximation signalée ci-dessous).
-- ─────────────────────────────────────────────────────────────────────────────

ALTER TABLE learners ADD COLUMN last_seen_at TIMESTAMP;

ALTER TABLE lesson_progress ADD COLUMN completed_at TIMESTAMP;

-- Reprise de l'existant : la dernière mise à jour d'une leçon terminée est la meilleure date de fin connue
UPDATE lesson_progress
   SET completed_at = COALESCE(updated_at, created_at)
 WHERE completed = TRUE AND completed_at IS NULL;

-- Dernier signe de vie connu : la plus récente de la dernière connexion et de la dernière leçon touchée
UPDATE learners l
   SET last_seen_at = GREATEST(
           l.last_login_at,
           (SELECT MAX(COALESCE(p.updated_at, p.created_at)) FROM lesson_progress p WHERE p.learner_id = l.id))
 WHERE l.last_login_at IS NOT NULL
    OR EXISTS (SELECT 1 FROM lesson_progress p WHERE p.learner_id = l.id);

CREATE TABLE learner_activity_days (
    learner_id UUID      NOT NULL REFERENCES learners (id),
    day        DATE      NOT NULL,
    first_at   TIMESTAMP NOT NULL,
    last_at    TIMESTAMP NOT NULL,
    PRIMARY KEY (learner_id, day)
);
CREATE INDEX idx_learner_activity_days_day ON learner_activity_days (day);

-- Les jours d'activité passés se déduisent des leçons déjà touchées (un jour par date de dernière mise à jour)
INSERT INTO learner_activity_days (learner_id, day, first_at, last_at)
SELECT p.learner_id, CAST(COALESCE(p.updated_at, p.created_at) AS DATE),
       MIN(COALESCE(p.updated_at, p.created_at)), MAX(COALESCE(p.updated_at, p.created_at))
  FROM lesson_progress p
 GROUP BY p.learner_id, CAST(COALESCE(p.updated_at, p.created_at) AS DATE)
ON CONFLICT DO NOTHING;
