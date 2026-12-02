package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Suspension de l'accès à une formation quand une échéance n'est pas réglée dans les délais.
 *
 * <p>Trois modes (variable {@code APP_PAYMENT_SUSPENSION_MODE}) :
 * <ul>
 *   <li>{@code OFF} (défaut) : rien ne change pour personne ;</li>
 *   <li>{@code DRY_RUN} (« mode à blanc ») : on journalise et on liste qui <i>serait</i> suspendu, sans rien couper ni écrire ;</li>
 *   <li>{@code ON} : l'accès est suspendu, les e-mails de suspension et de rétablissement partent.</li>
 * </ul>
 *
 * <p>La suspension est <b>calculée</b>, pas stockée : l'inscription reste {@code ACTIVE} (l'apprenant se connecte, voit ses paiements,
 * son attestation) et l'accès revient seul dès que le paiement est confirmé. La règle du retard est celle de {@link PaymentStanding}.
 */
@Component
@RequiredArgsConstructor
public class PaymentSuspensionPolicy {

    public enum Mode { OFF, DRY_RUN, ON }

    private final PaymentRepository paymentRepository;
    private final PaymentStanding standing;

    @Value("${app.payment.suspension.mode:OFF}")
    private String rawMode;

    public Mode mode() {
        try {
            return Mode.valueOf(rawMode.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException unknown) {
            return Mode.OFF;   // une valeur inconnue ne doit jamais couper un accès
        }
    }

    /** Vrai seulement en mode {@code ON}. */
    public boolean enforced() {
        return mode() == Mode.ON;
    }

    /** Échéances en retard de l'inscription, quel que soit le mode (la plus ancienne d'abord). */
    public List<Payment> overdueOf(UUID registrationId) {
        return paymentRepository.findOverdueByRegistrationIds(List.of(registrationId), standing.overdueBefore(standing.today()));
    }

    /** L'accès de cette inscription est-il suspendu en ce moment ? Toujours faux hors du mode {@code ON}. */
    public boolean isSuspended(Enrollment enrollment) {
        return enforced() && enrollment != null && !overdueOf(enrollment.getRegistration().getId()).isEmpty();
    }

    /** Parmi ces accès, les inscriptions suspendues (une seule requête). Vide hors du mode {@code ON}. */
    public Set<UUID> suspendedRegistrationIds(Collection<Enrollment> enrollments) {
        if (!enforced() || enrollments.isEmpty()) return Set.of();
        Set<UUID> ids = enrollments.stream().map(e -> e.getRegistration().getId()).collect(Collectors.toSet());
        return new HashSet<>(paymentRepository.findOverdueByRegistrationIds(ids, standing.overdueBefore(standing.today())).stream()
                .map(p -> p.getRegistration().getId()).collect(Collectors.toSet()));
    }
}
