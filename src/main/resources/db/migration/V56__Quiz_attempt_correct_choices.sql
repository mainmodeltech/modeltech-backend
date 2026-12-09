-- Instantané de la correction d'une tentative : question -> bonne réponse AU MOMENT où elle a été rendue.
-- La banque de questions peut évoluer ensuite (bonne réponse modifiée, question supprimée) : sans cet instantané,
-- le détail question par question d'une tentative passée ne pourrait plus être relu fidèlement.
-- Une question présente dans la carte = notée dans cette tentative (valeur nulle si elle n'avait aucune bonne réponse).
-- Additif et facultatif : les tentatives antérieures restent à NULL (le détail est alors reconstitué puis contrôlé
-- contre la note enregistrée, ou déclaré indisponible).

ALTER TABLE quiz_attempts ADD COLUMN correct_choices JSONB;
