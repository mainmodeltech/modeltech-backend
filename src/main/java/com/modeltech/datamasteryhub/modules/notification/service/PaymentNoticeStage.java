package com.modeltech.datamasteryhub.modules.notification.service;

/**
 * Étapes des e-mails d'échéance d'un paiement. {@code daysBeforeDue} : nombre de jours avant la date limite où l'étape part
 * (0 = le jour même, négatif = après l'échéance).
 */
public enum PaymentNoticeStage {
    J_MINUS_7(7),
    J_MINUS_2(2),
    DUE_DAY(0),
    /** Le lendemain de l'échéance : l'accès à la formation est suspendu. */
    OVERDUE(-1),
    /** Le paiement en retard a été confirmé : l'accès est rétabli. */
    RESTORED(0);

    private final int daysBeforeDue;

    PaymentNoticeStage(int daysBeforeDue) {
        this.daysBeforeDue = daysBeforeDue;
    }

    public int daysBeforeDue() {
        return daysBeforeDue;
    }

    /** L'étape de relance qui correspond au nombre de jours restants avant l'échéance ; {@code null} s'il est trop tôt. */
    public static PaymentNoticeStage reminderFor(long daysLeft) {
        if (daysLeft < 0) return null;
        if (daysLeft == 0) return DUE_DAY;
        if (daysLeft <= J_MINUS_2.daysBeforeDue) return J_MINUS_2;
        if (daysLeft <= J_MINUS_7.daysBeforeDue) return J_MINUS_7;
        return null;
    }
}
