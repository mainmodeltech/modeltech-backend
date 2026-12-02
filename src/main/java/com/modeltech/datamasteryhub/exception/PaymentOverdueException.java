package com.modeltech.datamasteryhub.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Accès à une formation refusé parce qu'une échéance de paiement n'a pas été réglée dans les délais. Réponse 403 avec le code
 * {@value #CODE} (dans {@code validationErrors.code}) : le site affiche alors l'écran « Accès suspendu » avec le bouton de paiement,
 * sans confondre ce cas avec un simple défaut de droit.
 */
public class PaymentOverdueException extends ResponseStatusException {

    public static final String CODE = "PAYMENT_OVERDUE";

    public PaymentOverdueException() {
        super(HttpStatus.FORBIDDEN, "Votre accès à cette formation est suspendu : une échéance de paiement n'a pas été réglée. "
                + "Régularisez-la depuis « Mes paiements » : l'accès est rétabli dès que le paiement est confirmé.");
    }
}
