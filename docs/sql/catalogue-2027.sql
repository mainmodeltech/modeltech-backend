-- Catalogue 2027 : formations, domaines et simulateur, d'après model-technologie-catalogue (version du 27 novembre 2026).
-- Généré par un script à partir du catalogue : ne pas modifier à la main, régénérer.
-- À exécuter UNE FOIS par environnement (local, staging, production) après vérification. Il est idempotent : le relancer ne change rien de plus.
--
--   1) Lire la requête de contrôle (section 0) pour voir l'état actuel.
--   2) Exécuter le script. Il ne supprime rien : l'offre PSM I / CAPM est seulement dépubliée (ses inscriptions restent consultables).
--   3) Vérifier avec la section finale, puis relire le site et le back-office.
--
-- Les formations existantes sont identifiées par leur adresse (slug) : /formations/power-bi-business-intelligence et
-- /formations/data-analyst-python-sql restent valides. La prochaine cohorte (5 janvier 2027, inscriptions jusqu'au 31 décembre 2026) est créée
-- pour chaque formation (section 6) ; les cohortes suivantes se créent dans le back-office (Catalogue → Sessions).
-- Exécution (local) : docker exec -i modeltech-backend-db-1 psql -U <utilisateur> -d <base> -v ON_ERROR_STOP=1 < docs/sql/catalogue-2027.sql

BEGIN;

-- 0) Contrôle (avant)
SELECT slug, title, price, price_amount, published FROM bootcamps WHERE is_deleted = false ORDER BY display_order;

-- 1) Domaines
UPDATE domains SET description = 'Power BI, Excel, Python et SQL : conçues et dispensées par Model Technologie.' WHERE slug = 'data-bi';

UPDATE domains
   SET name = 'IA générative',
       description = 'Utiliser l''IA générative au travail : des instructions utiles, fiables et réutilisables.',
       badge = 'NOUVEAU', coming_soon = false, visible = true, display_order = 1
 WHERE slug = 'ia';

-- L'offre de gestion de projet (PSM I / CAPM) est retirée du catalogue
UPDATE domains SET visible = false WHERE slug = 'gestion-de-projet-agile';
UPDATE bootcamps SET published = false WHERE slug = 'scrum-master-certifie-psm1';

-- 2) Bootcamp Power BI — Reporting & tableaux de bord
INSERT INTO bootcamps (slug, title, description, tagline, duration, audience, prerequisites, price, price_amount, currency, benefits, category, tag, icon_name, color_key, featured, published, display_order, domain_id, delivered_by, level, format, certification_prep, target_roles, profiles, tools, curriculum, outcomes, certification)
VALUES (
  'power-bi-business-intelligence',
  'Bootcamp Power BI — Reporting & tableaux de bord',
  'Passez du tableur au tableau de bord interactif : des reportings fiables, à jour et partagés, sans copier-coller.',
  'Du tableur au tableau de bord',
  '6 semaines',
  'Professionnels de la banque, de la finance, des RH, du commercial et des ONG qui produisent des reportings.',
  'Utilisation courante d''Excel. Aucune connaissance de Power BI.',
  '150 000 FCFA',
  150000,
  'XOF',
  ARRAY['Connecter et nettoyer vos sources avec Power Query','Construire un modèle de données propre','Écrire les mesures DAX essentielles : cumuls, comparaisons N-1, ratios','Concevoir un tableau de bord clair et interactif','Publier, actualiser et partager vos rapports'],
  'bi',
  'Formation phare',
  'BarChart3',
  'primary',
  true,
  true,
  0,
  (SELECT id FROM domains WHERE slug = 'data-bi'),
  'INTERNAL',
  'DEBUTANT',
  'HYBRIDE',
  'Microsoft Power BI Data Analyst (PL-300), en option',
  ARRAY['Banque & Finance','Comptabilité & Audit','RH','Commercial','ONG'],
  $j$[{"icon": "", "label": "Banque"}, {"icon": "", "label": "Finance"}, {"icon": "", "label": "RH"}, {"icon": "", "label": "Commercial"}, {"icon": "", "label": "ONG"}]$j$::jsonb,
  '[]'::jsonb,
  $j$[{"week": "Semaine 1", "title": "Importer et préparer", "hours": "Live de 2 h", "topics": ["Power BI Desktop, connexion à Excel, CSV et bases de données, nettoyage et fusion avec Power Query."], "project": ""}, {"week": "Semaine 2", "title": "Modéliser", "hours": "Live de 2 h", "topics": ["Tables de faits et de dimensions, relations, table de dates, premières mesures."], "project": ""}, {"week": "Semaine 3", "title": "Analyser avec DAX", "hours": "Live de 2 h", "topics": ["CALCULATE et les filtres, intelligence temporelle, indicateurs clés."], "project": ""}, {"week": "Semaine 4", "title": "Visualiser et partager", "hours": "Live de 2 h", "topics": ["Conception du rapport, interactions, publication sur Power BI Service, actualisation, sécurité."], "project": ""}, {"week": "15 jours", "title": "Projet final", "hours": "", "topics": ["Un tableau de bord sur un cas métier ou vos données, présenté au Demo Day."], "project": "Un tableau de bord publié."}]$j$::jsonb,
  $j$[{"stat": "6", "label": "semaines : 4 de cours et 15 jours de projet"}, {"stat": "10", "label": "participants maximum par cohorte"}, {"stat": "30 à 50", "label": "heures de cours vidéo, accès 3 mois"}, {"stat": "1", "label": "tableau de bord publié à la fin"}]$j$::jsonb,
  $j${"name": "Certificat Model Technologie, vérifiable en ligne", "logo": "", "description": "Délivré après validation du projet final, à afficher sur LinkedIn. En option : accompagnement à la certification Microsoft PL-300."}$j$::jsonb
)
ON CONFLICT (slug) DO UPDATE SET
  title = EXCLUDED.title, description = EXCLUDED.description, tagline = EXCLUDED.tagline, duration = EXCLUDED.duration, audience = EXCLUDED.audience, prerequisites = EXCLUDED.prerequisites, price = EXCLUDED.price, price_amount = EXCLUDED.price_amount, benefits = EXCLUDED.benefits, category = EXCLUDED.category, tag = EXCLUDED.tag, icon_name = EXCLUDED.icon_name, color_key = EXCLUDED.color_key, featured = EXCLUDED.featured, published = EXCLUDED.published, display_order = EXCLUDED.display_order, domain_id = EXCLUDED.domain_id, level = EXCLUDED.level, format = EXCLUDED.format, certification_prep = EXCLUDED.certification_prep, target_roles = EXCLUDED.target_roles, profiles = EXCLUDED.profiles, tools = EXCLUDED.tools, curriculum = EXCLUDED.curriculum, outcomes = EXCLUDED.outcomes, certification = EXCLUDED.certification, is_deleted = false, updated_at = now();

-- 3) Bootcamp Excel Automatisation (VBA)
INSERT INTO bootcamps (slug, title, description, tagline, duration, audience, prerequisites, price, price_amount, currency, benefits, category, tag, icon_name, color_key, featured, published, display_order, domain_id, delivered_by, level, format, certification_prep, target_roles, profiles, tools, curriculum, outcomes, certification)
VALUES (
  'excel-automatisation-vba',
  'Bootcamp Excel Automatisation (VBA)',
  'Automatisez vos fichiers Excel et vos tâches répétitives : consolidations, mises en forme et rapports en un clic.',
  'Vos fichiers Excel, en un clic',
  '6 semaines',
  'Comptables, contrôleurs de gestion, assistants de direction et équipes back-office.',
  'Excel intermédiaire : formules, RECHERCHEV ou RECHERCHEX, tableaux croisés dynamiques.',
  '100 000 FCFA',
  100000,
  'XOF',
  ARRAY['Enregistrer, lire et modifier une macro','Écrire vos procédures VBA avec conditions et boucles','Consolider plusieurs fichiers ou feuilles automatiquement','Générer et exporter un rapport mis en forme en un clic','Créer un formulaire de saisie fiable pour votre équipe'],
  'data',
  NULL,
  'Code2',
  'accent',
  false,
  true,
  1,
  (SELECT id FROM domains WHERE slug = 'data-bi'),
  'INTERNAL',
  'INTERMEDIAIRE',
  'HYBRIDE',
  NULL,
  ARRAY['Comptabilité & Audit','Banque & Finance','Assistanat de direction','Back-office'],
  $j$[{"icon": "", "label": "Comptabilité"}, {"icon": "", "label": "Contrôle de gestion"}, {"icon": "", "label": "Assistanat de direction"}, {"icon": "", "label": "Back-office"}]$j$::jsonb,
  '[]'::jsonb,
  $j$[{"week": "Semaine 1", "title": "Fondations", "hours": "Live de 2 h", "topics": ["Enregistreur de macros, éditeur VBA, objets classeur, feuille et cellule, variables."], "project": ""}, {"week": "Semaine 2", "title": "Logique", "hours": "Live de 2 h", "topics": ["Conditions, boucles, gestion des erreurs et débogage."], "project": ""}, {"week": "Semaine 3", "title": "Automatiser un reporting", "hours": "Live de 2 h", "topics": ["Consolidation de fichiers, mise en forme automatique, tableaux croisés pilotés par VBA, export PDF."], "project": ""}, {"week": "Semaine 4", "title": "Outils métier", "hours": "Live de 2 h", "topics": ["Formulaires de saisie, boutons, envoi d'e-mails depuis Excel, bonnes pratiques et sécurité."], "project": ""}, {"week": "15 jours", "title": "Projet final", "hours": "", "topics": ["Automatiser un fichier réel de votre activité, présenté au Demo Day."], "project": "Un fichier de votre activité automatisé de bout en bout."}]$j$::jsonb,
  $j$[{"stat": "6", "label": "semaines : 4 de cours et 15 jours de projet"}, {"stat": "10", "label": "participants maximum par cohorte"}, {"stat": "30 à 50", "label": "heures de cours vidéo, accès 3 mois"}, {"stat": "1", "label": "fichier de votre activité automatisé de bout en bout"}]$j$::jsonb,
  $j${"name": "Certificat Model Technologie, vérifiable en ligne", "logo": "", "description": "Délivré après validation du projet final, à afficher sur LinkedIn."}$j$::jsonb
)
ON CONFLICT (slug) DO UPDATE SET
  title = EXCLUDED.title, description = EXCLUDED.description, tagline = EXCLUDED.tagline, duration = EXCLUDED.duration, audience = EXCLUDED.audience, prerequisites = EXCLUDED.prerequisites, price = EXCLUDED.price, price_amount = EXCLUDED.price_amount, benefits = EXCLUDED.benefits, category = EXCLUDED.category, tag = EXCLUDED.tag, icon_name = EXCLUDED.icon_name, color_key = EXCLUDED.color_key, featured = EXCLUDED.featured, published = EXCLUDED.published, display_order = EXCLUDED.display_order, domain_id = EXCLUDED.domain_id, level = EXCLUDED.level, format = EXCLUDED.format, certification_prep = EXCLUDED.certification_prep, target_roles = EXCLUDED.target_roles, profiles = EXCLUDED.profiles, tools = EXCLUDED.tools, curriculum = EXCLUDED.curriculum, outcomes = EXCLUDED.outcomes, certification = EXCLUDED.certification, is_deleted = false, updated_at = now();

-- 4) Bootcamp Data Analyst Python & SQL
INSERT INTO bootcamps (slug, title, description, tagline, duration, audience, prerequisites, price, price_amount, currency, benefits, category, tag, icon_name, color_key, featured, published, display_order, domain_id, delivered_by, level, format, certification_prep, target_roles, profiles, tools, curriculum, outcomes, certification)
VALUES (
  'data-analyst-python-sql',
  'Bootcamp Data Analyst Python & SQL',
  'Apprenez à collecter, nettoyer, analyser et présenter des données avec Python et SQL, en partant de zéro.',
  'De zéro à l''analyse complète',
  '8 semaines',
  'Jeunes diplômés, personnes en reconversion et professionnels qui visent un poste de data analyst.',
  'Aucun. Un ordinateur et une connexion internet suffisent.',
  '175 000 FCFA',
  175000,
  'XOF',
  ARRAY['Programmer en Python : variables, conditions, boucles, fonctions','Manipuler et nettoyer des données avec pandas','Interroger une base de données en SQL, jointures comprises','Produire des graphiques qui racontent une analyse','Livrer une application de restitution avec Streamlit'],
  'python',
  NULL,
  'Code2',
  'accent',
  false,
  true,
  2,
  (SELECT id FROM domains WHERE slug = 'data-bi'),
  'INTERNAL',
  'DEBUTANT',
  'HYBRIDE',
  NULL,
  ARRAY['Banque & Finance','RH','Commercial'],
  $j$[{"icon": "", "label": "Jeunes diplômés"}, {"icon": "", "label": "Reconversion"}, {"icon": "", "label": "Futurs data analysts"}]$j$::jsonb,
  '[]'::jsonb,
  $j$[{"week": "Semaine 1", "title": "Bases de Python", "hours": "Live de 2 h", "topics": ["Variables, types, conditions, boucles, fonctions."], "project": ""}, {"week": "Semaine 2", "title": "Données avec pandas", "hours": "Live de 2 h", "topics": ["Lire des fichiers CSV et Excel, filtrer, trier, regrouper."], "project": ""}, {"week": "Semaine 3", "title": "Nettoyer et visualiser", "hours": "Live de 2 h", "topics": ["Valeurs manquantes, fusions, graphiques avec Matplotlib et Seaborn."], "project": ""}, {"week": "Semaine 4", "title": "SQL fondamental", "hours": "Live de 2 h", "topics": ["SELECT, filtres, tris, agrégations, GROUP BY."], "project": ""}, {"week": "Semaine 5", "title": "SQL avancé", "hours": "Live de 2 h", "topics": ["Jointures, sous-requêtes, interroger une base depuis Python."], "project": ""}, {"week": "Semaine 6", "title": "Restituer", "hours": "Live de 2 h", "topics": ["Construire une application Streamlit et raconter une analyse."], "project": ""}, {"week": "15 jours", "title": "Projet final", "hours": "", "topics": ["Analyse complète et application, présentées au Demo Day."], "project": "Une analyse complète et une application web de restitution."}]$j$::jsonb,
  $j$[{"stat": "8", "label": "semaines : 6 de cours et 15 jours de projet"}, {"stat": "10", "label": "participants maximum par cohorte"}, {"stat": "30 à 50", "label": "heures de cours vidéo, accès 3 mois"}, {"stat": "1", "label": "analyse complète et application de restitution"}]$j$::jsonb,
  $j${"name": "Certificat Model Technologie, vérifiable en ligne", "logo": "", "description": "Délivré après validation du projet final, à afficher sur LinkedIn."}$j$::jsonb
)
ON CONFLICT (slug) DO UPDATE SET
  title = EXCLUDED.title, description = EXCLUDED.description, tagline = EXCLUDED.tagline, duration = EXCLUDED.duration, audience = EXCLUDED.audience, prerequisites = EXCLUDED.prerequisites, price = EXCLUDED.price, price_amount = EXCLUDED.price_amount, benefits = EXCLUDED.benefits, category = EXCLUDED.category, tag = EXCLUDED.tag, icon_name = EXCLUDED.icon_name, color_key = EXCLUDED.color_key, featured = EXCLUDED.featured, published = EXCLUDED.published, display_order = EXCLUDED.display_order, domain_id = EXCLUDED.domain_id, level = EXCLUDED.level, format = EXCLUDED.format, certification_prep = EXCLUDED.certification_prep, target_roles = EXCLUDED.target_roles, profiles = EXCLUDED.profiles, tools = EXCLUDED.tools, curriculum = EXCLUDED.curriculum, outcomes = EXCLUDED.outcomes, certification = EXCLUDED.certification, is_deleted = false, updated_at = now();

-- 5) Prompt engineering pour professionnels (formation IA, nouvelle)
-- Le montant numérique (utilisé pour le paiement) est celui du format Standard, recommandé ; les trois formats sont décrits dans le texte.
INSERT INTO bootcamps (slug, title, description, tagline, duration, audience, prerequisites, price, price_amount, currency, benefits, category, tag, icon_name, color_key, featured, published, display_order, domain_id, delivered_by, level, format, certification_prep, target_roles, profiles, tools, curriculum, outcomes, certification)
VALUES (
  'prompt-engineering-professionnels',
  'Prompt engineering pour professionnels',
  'Des instructions utiles, fiables et réutilisables pour ChatGPT, Claude, Gemini ou Copilot. Animée par Aboubacar Cédric Zagba, spécialiste BI et ingénieur du prompt.',
  'Des prompts fiables et réutilisables',
  '12 h (format Standard)',
  'Managers, assistants, équipes RH, finance, commerciales, communication et data qui veulent gagner du temps sur leurs écrits, synthèses et analyses. Entreprises qui veulent cadrer l''usage de l''IA.',
  'Aucun prérequis technique.',
  '100 000 FCFA',
  100000,
  'XOF',
  ARRAY['Expliquer le fonctionnement d''un modèle génératif et ses limites','Rédiger un prompt structuré en 6 briques','Améliorer méthodiquement une réponse faible','Protéger les données et vérifier les faits'],
  'ai',
  'Nouveau',
  'Sparkles',
  'accent',
  false,
  true,
  3,
  (SELECT id FROM domains WHERE slug = 'ia'),
  'INTERNAL',
  'DEBUTANT',
  'HYBRIDE',
  NULL,
  ARRAY['RH','Banque & Finance','Commercial','Communication'],
  $j$[{"icon": "", "label": "Managers"}, {"icon": "", "label": "Assistants"}, {"icon": "", "label": "RH"}, {"icon": "", "label": "Finance"}, {"icon": "", "label": "Commercial et communication"}]$j$::jsonb,
  '[]'::jsonb,
  $j$[{"week": "Module 1", "title": "Comprendre l'IA générative", "hours": "1 h 30", "topics": ["Modèles de langage, tokens, limites."], "project": ""}, {"week": "Module 2", "title": "Construire un bon prompt", "hours": "1 h 30", "topics": ["Les 6 briques : rôle, contexte, tâche, format, contraintes, exemples. 1 atelier."], "project": ""}, {"week": "Module 3", "title": "Techniques et cadres", "hours": "2 h 30", "topics": ["12 techniques, 7 cadres (REACTOR, STAR…). 3 ateliers."], "project": ""}, {"week": "Module 4", "title": "Itérer et fiabiliser", "hours": "1 h", "topics": ["Cycle d'itération, diagnostic, grille qualité. 1 atelier."], "project": ""}, {"week": "Module 5", "title": "Cas d'usage métiers", "hours": "2 h 30", "topics": ["RH, finance, opérations, data, communication. 3 ateliers."], "project": ""}, {"week": "Module 6", "title": "Sécurité et responsabilité", "hours": "1 h", "topics": ["Hallucinations, confidentialité, injection de prompt. 1 atelier."], "project": ""}, {"week": "Module 7", "title": "Mise en pratique et adoption", "hours": "2 h", "topics": ["Bibliothèque de prompts, déploiement, mesure de la valeur, quiz. 2 ateliers."], "project": "Une bibliothèque personnelle de 10 prompts prête à l'emploi."}]$j$::jsonb,
  $j$[{"stat": "12 h", "label": "en 7 modules (format Standard)"}, {"stat": "11", "label": "ateliers sur des tâches réelles"}, {"stat": "10", "label": "prompts dans votre bibliothèque personnelle"}]$j$::jsonb,
  $j${"name": "Attestation Model Technologie", "logo": "", "description": "Délivrée après quiz et prompt métier validés. Support complet, modèle universel de prompt et grille qualité inclus."}$j$::jsonb
)
ON CONFLICT (slug) DO UPDATE SET
  title = EXCLUDED.title, description = EXCLUDED.description, tagline = EXCLUDED.tagline, duration = EXCLUDED.duration, audience = EXCLUDED.audience, prerequisites = EXCLUDED.prerequisites, price = EXCLUDED.price, price_amount = EXCLUDED.price_amount, benefits = EXCLUDED.benefits, category = EXCLUDED.category, tag = EXCLUDED.tag, icon_name = EXCLUDED.icon_name, color_key = EXCLUDED.color_key, featured = EXCLUDED.featured, published = EXCLUDED.published, display_order = EXCLUDED.display_order, domain_id = EXCLUDED.domain_id, level = EXCLUDED.level, format = EXCLUDED.format, certification_prep = EXCLUDED.certification_prep, target_roles = EXCLUDED.target_roles, profiles = EXCLUDED.profiles, tools = EXCLUDED.tools, curriculum = EXCLUDED.curriculum, outcomes = EXCLUDED.outcomes, certification = EXCLUDED.certification, is_deleted = false, updated_at = now();

-- 6) Prochaine cohorte : 5 janvier 2027, inscriptions ouvertes jusqu'au 31 décembre 2026.
-- Hypothèses à confirmer : la fin de chaque cohorte = début + durée totale annoncée ; early-bird jusqu'au 21 décembre 2026 (15 jours avant le démarrage) ;
-- le Prompt engineering est ouvert à la même date (format Standard, sans date de fin).
UPDATE bootcamp_sessions SET session_name = 'Cohorte du 5 janvier 2027', cohort_number = NULL, year = 2027, end_date = '2027-02-16', registration_deadline = '2026-12-31', max_participants = 10, is_full = false, status = 'OPEN', format = 'HYBRID', location = 'En ligne, une séance à Dakar', schedule = 'Live le samedi matin', price_override = NULL, price_override_amount = NULL, early_bird_price = '130 000 FCFA', early_bird_amount = 130000, early_bird_deadline = '2026-12-21', is_featured = true, published = true, is_deleted = false
 WHERE start_date = '2027-01-05' AND bootcamp_id = (SELECT id FROM bootcamps WHERE slug = 'power-bi-business-intelligence');
INSERT INTO bootcamp_sessions (bootcamp_id, session_name, cohort_number, year, start_date, end_date, registration_deadline, max_participants,
                               current_participants, is_full, status, format, location, schedule, early_bird_price, early_bird_amount,
                               early_bird_deadline, is_featured, published)
SELECT b.id, 'Cohorte du 5 janvier 2027', NULL, 2027, '2027-01-05', '2027-02-16', '2026-12-31', 10, 0, false, 'OPEN', 'HYBRID',
       'En ligne, une séance à Dakar', 'Live le samedi matin', '130 000 FCFA', 130000, '2026-12-21', true, true
  FROM bootcamps b WHERE b.slug = 'power-bi-business-intelligence'
   AND NOT EXISTS (SELECT 1 FROM bootcamp_sessions s WHERE s.bootcamp_id = b.id AND s.start_date = '2027-01-05' AND s.is_deleted = false);

UPDATE bootcamp_sessions SET session_name = 'Cohorte du 5 janvier 2027', cohort_number = NULL, year = 2027, end_date = '2027-02-16', registration_deadline = '2026-12-31', max_participants = 10, is_full = false, status = 'OPEN', format = 'HYBRID', location = 'En ligne, une séance à Dakar', schedule = 'Live le samedi matin', price_override = NULL, price_override_amount = NULL, early_bird_price = '85 000 FCFA', early_bird_amount = 85000, early_bird_deadline = '2026-12-21', is_featured = false, published = true, is_deleted = false
 WHERE start_date = '2027-01-05' AND bootcamp_id = (SELECT id FROM bootcamps WHERE slug = 'excel-automatisation-vba');
INSERT INTO bootcamp_sessions (bootcamp_id, session_name, cohort_number, year, start_date, end_date, registration_deadline, max_participants,
                               current_participants, is_full, status, format, location, schedule, early_bird_price, early_bird_amount,
                               early_bird_deadline, is_featured, published)
SELECT b.id, 'Cohorte du 5 janvier 2027', NULL, 2027, '2027-01-05', '2027-02-16', '2026-12-31', 10, 0, false, 'OPEN', 'HYBRID',
       'En ligne, une séance à Dakar', 'Live le samedi matin', '85 000 FCFA', 85000, '2026-12-21', false, true
  FROM bootcamps b WHERE b.slug = 'excel-automatisation-vba'
   AND NOT EXISTS (SELECT 1 FROM bootcamp_sessions s WHERE s.bootcamp_id = b.id AND s.start_date = '2027-01-05' AND s.is_deleted = false);

UPDATE bootcamp_sessions SET session_name = 'Cohorte du 5 janvier 2027', cohort_number = NULL, year = 2027, end_date = '2027-03-02', registration_deadline = '2026-12-31', max_participants = 10, is_full = false, status = 'OPEN', format = 'HYBRID', location = 'En ligne, une séance à Dakar', schedule = 'Live le samedi matin', price_override = NULL, price_override_amount = NULL, early_bird_price = '150 000 FCFA', early_bird_amount = 150000, early_bird_deadline = '2026-12-21', is_featured = false, published = true, is_deleted = false
 WHERE start_date = '2027-01-05' AND bootcamp_id = (SELECT id FROM bootcamps WHERE slug = 'data-analyst-python-sql');
INSERT INTO bootcamp_sessions (bootcamp_id, session_name, cohort_number, year, start_date, end_date, registration_deadline, max_participants,
                               current_participants, is_full, status, format, location, schedule, early_bird_price, early_bird_amount,
                               early_bird_deadline, is_featured, published)
SELECT b.id, 'Cohorte du 5 janvier 2027', NULL, 2027, '2027-01-05', '2027-03-02', '2026-12-31', 10, 0, false, 'OPEN', 'HYBRID',
       'En ligne, une séance à Dakar', 'Live le samedi matin', '150 000 FCFA', 150000, '2026-12-21', false, true
  FROM bootcamps b WHERE b.slug = 'data-analyst-python-sql'
   AND NOT EXISTS (SELECT 1 FROM bootcamp_sessions s WHERE s.bootcamp_id = b.id AND s.start_date = '2027-01-05' AND s.is_deleted = false);

UPDATE bootcamp_sessions SET session_name = 'Cohorte du 5 janvier 2027', cohort_number = NULL, year = 2027, end_date = NULL, registration_deadline = '2026-12-31', max_participants = 10, is_full = false, status = 'OPEN', format = 'HYBRID', location = 'En ligne, une séance à Dakar', schedule = 'Séances de 2 h (format Standard)', price_override = NULL, price_override_amount = NULL, early_bird_price = '85 000 FCFA', early_bird_amount = 85000, early_bird_deadline = '2026-12-21', is_featured = false, published = true, is_deleted = false
 WHERE start_date = '2027-01-05' AND bootcamp_id = (SELECT id FROM bootcamps WHERE slug = 'prompt-engineering-professionnels');
INSERT INTO bootcamp_sessions (bootcamp_id, session_name, cohort_number, year, start_date, end_date, registration_deadline, max_participants,
                               current_participants, is_full, status, format, location, schedule, early_bird_price, early_bird_amount,
                               early_bird_deadline, is_featured, published)
SELECT b.id, 'Cohorte du 5 janvier 2027', NULL, 2027, '2027-01-05', NULL, '2026-12-31', 10, 0, false, 'OPEN', 'HYBRID',
       'En ligne, une séance à Dakar', 'Séances de 2 h (format Standard)', '85 000 FCFA', 85000, '2026-12-21', false, true
  FROM bootcamps b WHERE b.slug = 'prompt-engineering-professionnels'
   AND NOT EXISTS (SELECT 1 FROM bootcamp_sessions s WHERE s.bootcamp_id = b.id AND s.start_date = '2027-01-05' AND s.is_deleted = false);

-- 7) Formations liées (affichées en bas de la fiche)
INSERT INTO bootcamp_related (bootcamp_id, related_bootcamp_id)
SELECT a.id, b.id FROM bootcamps a, bootcamps b
 WHERE (a.slug, b.slug) IN (
   ('power-bi-business-intelligence','excel-automatisation-vba'), ('excel-automatisation-vba','power-bi-business-intelligence'),
   ('power-bi-business-intelligence','data-analyst-python-sql'),  ('data-analyst-python-sql','power-bi-business-intelligence'))
ON CONFLICT DO NOTHING;
DELETE FROM bootcamp_related WHERE related_bootcamp_id IN (SELECT id FROM bootcamps WHERE slug = 'scrum-master-certifie-psm1')
                                OR bootcamp_id IN (SELECT id FROM bootcamps WHERE slug = 'scrum-master-certifie-psm1');

-- 8) Simulateur PL-300 : un seul forfait, 35 000 FCFA, accès 2 mois
-- À VALIDER avant la production : le nombre d'examens blancs (colonne exam_attempts) n'est pas précisé dans le catalogue ; il est conservé tel quel.
UPDATE sim_plan SET name = 'Simulateur d''examen PL-300', price_xof = 35000, duration_days = 60 WHERE code = 'PRO';
UPDATE sim_plan SET active = false WHERE code IN ('ESSENTIEL', 'PRO_COACHING');

-- 9) Vérification (après)
SELECT slug, title, price, price_amount, published, featured, display_order FROM bootcamps WHERE is_deleted = false ORDER BY display_order;
SELECT slug, name, coming_soon, visible FROM domains ORDER BY display_order;
SELECT code, name, price_xof, duration_days, exam_attempts, active FROM sim_plan ORDER BY code;
SELECT b.slug, s.session_name, s.start_date, s.registration_deadline, s.status, s.early_bird_price, s.early_bird_deadline FROM bootcamp_sessions s JOIN bootcamps b ON b.id = s.bootcamp_id WHERE s.is_deleted = false AND s.start_date >= current_date ORDER BY s.start_date, b.display_order;

COMMIT;
