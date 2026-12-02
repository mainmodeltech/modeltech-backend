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

## Variables

| Variable | Défaut | Rôle |
|---|---|---|
| `APP_PAYMENT_GRACE_DAYS` | `0` | Jours de tolérance après la date limite avant de parler de retard |
| `APP_PAYMENT_REMINDER_DAYS` | `2` | Délai des relances classiques ; sert aussi à distinguer une vraie échéance d'un délai court |
| `APP_PAYMENT_REMINDER_CRON` | `0 0 9 * * *` | Heure du balayage quotidien |
