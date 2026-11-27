-- Catalogue 2027 : formations, domaines et simulateur, d'après model-technologie-catalogue (version du 27 novembre 2026).
-- Généré par un script à partir du catalogue : ne pas modifier à la main, régénérer.
-- À exécuter UNE FOIS par environnement (local, staging, production) après vérification. Il est idempotent : le relancer ne change rien de plus.
--
--   1) Lire la requête de contrôle (section 0) pour voir l'état actuel.
--   2) Exécuter le script. Il ne supprime rien : l'offre PSM I / CAPM est seulement dépubliée (ses inscriptions restent consultables).
--   3) Vérifier avec la section finale, puis relire le site et le back-office.
--
-- Les formations existantes sont identifiées par leur adresse (slug) : /formations/power-bi-business-intelligence et
-- /formations/data-analyst-python-sql restent valides. Aucune cohorte (session) n'est créée : les dates des prochaines cohortes sont à valider
-- (« à partir de janvier 2027 »). Tant qu'aucune cohorte n'est ouverte, le site propose « Être prévenu ».
-- Les tarifs early-bird se saisissent par cohorte, dans le back-office (règle : paiement complet au moins 15 jours avant le démarrage).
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
  'Des instructions utiles, fiables et réutilisables pour ChatGPT, Claude, Gemini ou Copilot. Trois formats : Express (1 journée, 60 000 FCFA), Standard (12 h en 6 séances de 2 h, 100 000 FCFA, early-bird 85 000 FCFA) et Étalé (4 demi-journées, 110 000 FCFA). Entreprises : 125 000 FCFA par participant en session ouverte, ou de 350 000 à 800 000 FCFA par groupe de 10. Animée par Aboubacar Cédric Zagba, spécialiste BI et ingénieur du prompt.',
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

-- 6) Formations liées (affichées en bas de la fiche)
INSERT INTO bootcamp_related (bootcamp_id, related_bootcamp_id)
SELECT a.id, b.id FROM bootcamps a, bootcamps b
 WHERE (a.slug, b.slug) IN (
   ('power-bi-business-intelligence','excel-automatisation-vba'), ('excel-automatisation-vba','power-bi-business-intelligence'),
   ('power-bi-business-intelligence','data-analyst-python-sql'),  ('data-analyst-python-sql','power-bi-business-intelligence'))
ON CONFLICT DO NOTHING;
DELETE FROM bootcamp_related WHERE related_bootcamp_id IN (SELECT id FROM bootcamps WHERE slug = 'scrum-master-certifie-psm1')
                                OR bootcamp_id IN (SELECT id FROM bootcamps WHERE slug = 'scrum-master-certifie-psm1');

-- 7) Simulateur PL-300 : un seul forfait, 35 000 FCFA, accès 2 mois
-- À VALIDER avant la production : le nombre d'examens blancs (colonne exam_attempts) n'est pas précisé dans le catalogue ; il est conservé tel quel.
UPDATE sim_plan SET name = 'Simulateur d''examen PL-300', price_xof = 35000, duration_days = 60 WHERE code = 'PRO';
UPDATE sim_plan SET active = false WHERE code IN ('ESSENTIEL', 'PRO_COACHING');

-- 8) Vérification (après)
SELECT slug, title, price, price_amount, published, featured, display_order FROM bootcamps WHERE is_deleted = false ORDER BY display_order;
SELECT slug, name, coming_soon, visible FROM domains ORDER BY display_order;
SELECT code, name, price_xof, duration_days, exam_attempts, active FROM sim_plan ORDER BY code;

COMMIT;
