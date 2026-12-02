package com.modeltech.datamasteryhub.modules.training.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Accès concernés par une échéance impayée après sa date limite : suspendus (mode {@code ON}) ou qui le seraient (mode à blanc).
 * Seules les personnes qui ont déjà un accès figurent ici : sans accès, il n'y a rien à suspendre.
 */
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class SuspensionOverview {

    /** OFF, DRY_RUN (mode à blanc : rien n'est coupé) ou ON. */
    private String mode;
    private List<Row> items;

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class Row {
        private UUID paymentId;
        private UUID registrationId;
        private String learnerName;
        private String email;
        private String formationTitle;
        private String sessionName;
        private int installmentNumber;
        private int installmentCount;
        private long amount;
        private String currency;
        private LocalDate dueDate;
        private long daysOverdue;
        /** Vrai si l'accès est effectivement coupé (mode ON) ; faux en mode à blanc ou désactivé. */
        private boolean suspended;
    }
}
