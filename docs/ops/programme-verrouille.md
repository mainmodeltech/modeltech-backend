# Programme verrouillé avant l'ouverture d'une cohorte

## Comportement

Avant la date d'ouverture de l'accès (début de la session), un apprenant inscrit voit le **programme de sa formation** : modules et leçons
(vidéo, quiz, live, ressources) **avec un cadenas**, sans pouvoir consulter aucun contenu. Le jour de l'ouverture, tout s'ouvre seul.

| Visible avant l'ouverture | Jamais livré avant l'ouverture |
|---|---|
| Titres des modules et des leçons, type, durée, nombre de questions d'un quiz, **date et heure** des lives, noms des ressources | Vidéo (lien, intégration), lien de connexion d'un live, **description** d'une leçon, lien d'une ressource |

- Les leçons en **brouillon** restent invisibles pour les apprenants : pour qu'une leçon apparaisse dans le programme verrouillé, la **publier**
  (ou la programmer) dans l'éditeur du programme.
- Le serveur ne livre pas ces contenus (`CourseContentAssembler.assemble(bootcamp, learnerView, locked)`) : le site ne fait qu'afficher.
- Le calendrier et les « prochains lives » du tableau de bord **listent** les lives d'une cohorte pas encore ouverte mais **sans lien de connexion**
  (auparavant, le lien était livré dès l'inscription).

## Ce qui ne change pas

Seule la **lecture du cours** accepte une inscription pas encore ouverte (`LearnerAccess.requireEnrollment`). Tous les autres accès restent fermés
avant l'ouverture (`LearnerAccess.requireAccess`, inchangé) : progression, quiz et évaluations, notes, questions au formateur, communauté, ressources,
certificats. Une cohorte déjà ouverte se comporte exactement comme avant (expiration à 12 mois comprise).

## Aperçu apprenant (personnel)

`GET /api/v1/admin/formations/{id}/content/preview` renvoie le programme **comme l'apprenant le voit une fois son accès ouvert** (brouillons absents,
vidéos, liens et ressources livrés), sans inscription ni progression. Mêmes droits que l'édition du programme ; lecture seule. Le bouton
« Aperçu apprenant » de l'éditeur ouvre `/admin/formations/{id}/apercu` ; progression, notes, questions et quiz y sont désactivés.

## Contrat

`GET /api/v1/learner/formations/{id}/course` renvoie en plus `locked` (booléen) et `opensOn` (date d'ouverture, présente quand `locked` est vrai).
Voir `docs/design/api-contract.md`.

## Vérifier à la main

1. Créer une session qui commence dans le futur, y inscrire un compte de test (paiement confirmé), publier quelques leçons.
2. Se connecter avec ce compte : la formation est « À venir » ; le programme est consultable avec ses cadenas (étape suivante : lot site).
3. Contrôle direct de l'API : la réponse ne contient ni `videoUrl`, ni `liveUrl`, ni description, ni URL de ressource.
