# Échéances de paiement : relances et retard

## Règle du retard (une seule définition, partout)

Une échéance est **en retard** quand elle est **en attente** (`PENDING`) et que sa date limite, plus le délai de grâce
(`APP_PAYMENT_GRACE_DAYS`, 0 par défaut), est **dépassée** (fuseau `APP_TIMEZONE`, Africa/Dakar par défaut). Un paiement **déclaré**
(`DECLARED` : l'apprenant dit avoir payé, l'équipe vérifie) n'est **jamais** en retard. Même définition pour les relances, la bannière
rouge de l'apprenant, l'écran Paiements de l'administration et la suspension (lot 2).

Classe : `PaymentStanding`.

## Calendrier des relances (lot 1)

Pour une **vraie échéance** (date limite plus lointaine que `APP_PAYMENT_REMINDER_DAYS`, 2 jours, après la création de l'échéance), un
e-mail part **à J-7, J-2 et le jour J** (balayage quotidien à 9 h, `APP_PAYMENT_REMINDER_CRON`). Chaque étape part **au plus une fois**
(table `payment_notice_log`, V51) ; si un balayage est manqué, seule l'étape en cours est envoyée, jamais celles dépassées ; une étape
dont la date précède la création de l'échéance est ignorée.

| Cas | Comportement |
|---|---|
| Paiement unique avec le délai par défaut (2 jours après l'acceptation) | **Inchangé** : relances classiques (J+2 après le lien, puis tous les 2 jours, 3 au plus) |
| Échéance réelle (ex. 2e et 3e échéances, ou date limite choisie) | Calendrier J-7 / J-2 / J ; **relances classiques seulement après la date limite** (le lendemain, 3 au plus) |
| Paiement déclaré, confirmé, annulé, remboursé | Aucune relance |
| Lien de paiement expiré | Aucune relance |

Le texte des e-mails ne promet une suspension que si `APP_PAYMENT_SUSPENSION_ENABLED=true` (lot 2).

## Bannière de l'apprenant

`GET /api/v1/learner/payments` renvoie pour chaque échéance `overdue` et `daysOverdue`. Le front affiche un bandeau rouge sur toutes les
pages de l'espace et un encadré rouge sur « Mes paiements » tant qu'une échéance est en retard.

## Contrôle avant d'activer la suspension (lot 2) : les retards déjà présents

Le jour où la suspension est activée, toute personne ayant une échéance en retard est concernée. À lister **avant** :

```sql
SELECT r.email, r.first_name, r.last_name, r.bootcamp_title, p.installment_number, p.installment_count, p.amount, p.due_date,
       CURRENT_DATE - p.due_date AS jours_de_retard
FROM payments p JOIN registrations r ON r.id = p.registration_id
WHERE p.is_deleted = false AND r.is_deleted = false AND p.status = 'PENDING' AND p.due_date < CURRENT_DATE
  AND r.status IN ('PAYMENT_PENDING', 'CONFIRMED')
ORDER BY p.due_date;
```

Pour chacun : confirmer le paiement s'il a été reçu hors site, ou prolonger la date limite.

## Suspension de l'accès (lot 2)

Quand une échéance est en retard, l'accès à la formation concernée est suspendu : **cours, vidéos, ressources, évaluations, projet,
communauté, questions, liens de live (calendrier, rappels), certificats automatiques**. La personne se connecte toujours, voit son tableau
de bord (le cours est marqué « Accès suspendu »), ses paiements, ses inscriptions et son attestation, et peut payer.

Classes : `PaymentSuspensionPolicy` (la règle), `LearnerAccess.requireAccess` (le point de blocage central), `PaymentDeadlineNotifier`
(e-mails), `PaymentSuspensionService` (liste admin). Le refus est un **403** avec `validationErrors.code = PAYMENT_OVERDUE`.

La suspension est **calculée, pas stockée** : l'inscription reste `ACTIVE` et l'accès **revient seul dès que l'équipe confirme le
paiement** (aucune tâche de nuit, aucune levée manuelle). Une échéance **déclarée** n'est jamais suspendue ; une première échéance
impayée n'a rien à suspendre (l'accès n'existe qu'après le premier paiement).

### Trois modes : `APP_PAYMENT_SUSPENSION_MODE`

| Mode | Effet |
|---|---|
| `OFF` (défaut) | Rien ne change pour personne. La liste « accès qui seraient suspendus » reste consultable |
| `DRY_RUN` (mode à blanc) | Rien n'est coupé ni envoyé. Le balayage de 9 h **journalise** qui serait suspendu (`[suspension, mode à blanc] …`) ; la page Paiements l'affiche |
| `ON` | Accès suspendu dès le lendemain de la date limite ; e-mail « Votre accès est suspendu » (une fois par échéance) ; e-mail « Accès rétabli » au paiement |

Une valeur inconnue vaut `OFF` : une faute de frappe ne peut jamais couper un accès.

### Mise en service conseillée

1. Déployer avec `OFF`. 2. Passer en `DRY_RUN` quelques jours et traiter la liste (page Paiements, panneau « seraient suspendus » ; requête SQL
ci-dessus) : confirmer les paiements reçus hors site, ou prolonger. 3. Prévenir les apprenants concernés. 4. Passer en `ON`.
Retour arrière immédiat : repasser en `OFF` (les accès reviennent aussitôt, rien n'est supprimé).

### Interface

- **Apprenant** : bandeau rouge sur toutes les pages (« Votre accès à … est suspendu ») ; écran « Accès suspendu » à la place du cours ou des
  évaluations, avec « Régler maintenant » et le lien WhatsApp ; cours marqué « Accès suspendu » sur le tableau de bord.
- **Administration** (`GET /api/v1/admin/payments/suspensions`, droit `PAYMENTS_VIEW`) : panneau sur la page Paiements.

## Prolonger un délai, lien de paiement, récapitulatif (lot 3)

| Action | Où | Effet |
|---|---|---|
| **Prolonger le délai** | `POST /api/v1/admin/payments/{id}/extend` (droit `PAYMENTS_MANAGE`) ; boutons « Prolonger » sur la page Paiements et dans le panneau des suspendus | Nouvelle date limite (postérieure à l'actuelle, pas dans le passé) avec **motif obligatoire**, tracée dans le journal d'audit (`PAYMENT_DUE_EXTENDED`). L'accès revient **aussitôt** ; le lien de paiement est valable jusqu'à la nouvelle date plus la durée habituelle ; le calendrier J-7 / J-2 / jour J et les relances **repartent** pour la nouvelle date. Réservé aux échéances en attente (pas aux déclarées ni payées) |
| **Renouveler le lien** | `POST /api/v1/admin/payments/{id}/renew-link` (droit `PAYMENTS_MANAGE`) | Rend de nouveau valable le lien d'une échéance en attente ou déclarée (le **même** lien, déjà envoyé, refonctionne). Journalisé (`PAYMENT_LINK_RENEWED`) |
| **Lien d'un suspendu** | automatique (mode `ON`) | Au balayage de 9 h, le lien expiré d'une échéance en retard est renouvelé : une personne suspendue peut toujours payer |
| **Confirmer le paiement** | bouton du panneau des suspendus (action existante) | L'accès revient ; e-mail « Accès rétabli » si la personne avait été prévenue de la suspension |

### Récapitulatif quotidien pour l'équipe

Chaque jour à 9 h (`APP_PAYMENT_REMINDER_CRON`), un e-mail est envoyé à l'adresse de l'équipe (`NOTIFICATION_EMAIL_TO`) avec :
les **échéances du jour** (la suspension n'intervient que le lendemain) et les **accès suspendus** (mode `ON`) ou **qui le seraient** (mode
`DRY_RUN`). 25 lignes au plus par section, avec le total. **Rien n'est envoyé s'il n'y a rien à signaler.** En mode `OFF`, seules les
échéances du jour sont signalées.

## Variables

| Variable | Défaut | Rôle |
|---|---|---|
| `APP_PAYMENT_SUSPENSION_MODE` | `OFF` | `OFF`, `DRY_RUN` ou `ON` (voir ci-dessus) |
| `APP_PAYMENT_GRACE_DAYS` | `0` | Jours de tolérance après la date limite avant de parler de retard |
| `APP_PAYMENT_REMINDER_DAYS` | `2` | Délai des relances classiques ; sert aussi à distinguer une vraie échéance d'un délai court |
| `APP_PAYMENT_REMINDER_CRON` | `0 0 9 * * *` | Heure du balayage quotidien |
