package com.modeltech.datamasteryhub.modules.training.service;

import com.modeltech.datamasteryhub.modules.training.dto.response.SuspensionOverview;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.entity.Payment;
import com.modeltech.datamasteryhub.modules.training.entity.Registration;
import com.modeltech.datamasteryhub.modules.training.enums.EnrollmentStatus;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import com.modeltech.datamasteryhub.modules.training.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Vue de l'administration : qui est (ou serait) suspendu pour une échéance impayée. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentSuspensionService {

    private static final Set<EnrollmentStatus> HAS_ACCESS = Set.of(EnrollmentStatus.ACTIVE, EnrollmentStatus.COMPLETED);

    private final PaymentRepository paymentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final PaymentStanding standing;
    private final PaymentSuspensionPolicy suspension;

    public SuspensionOverview overview() {
        LocalDate today = standing.today();
        boolean enforced = suspension.enforced();
        List<SuspensionOverview.Row> rows = paymentRepository.findAllOverdue(standing.overdueBefore(today)).stream()
                .filter(this::hasAccess)
                .map(p -> row(p, today, enforced))
                .toList();
        return SuspensionOverview.builder().mode(suspension.mode().name()).items(rows).build();
    }

    private boolean hasAccess(Payment p) {
        return enrollmentRepository.findByRegistrationIdAndIsDeletedFalse(p.getRegistration().getId())
                .map(Enrollment::getStatus).filter(HAS_ACCESS::contains).isPresent();
    }

    private SuspensionOverview.Row row(Payment p, LocalDate today, boolean enforced) {
        Registration r = p.getRegistration();
        return SuspensionOverview.Row.builder()
                .paymentId(p.getId())
                .registrationId(r.getId())
                .learnerName(((r.getFirstName() == null ? "" : r.getFirstName()) + " " + (r.getLastName() == null ? "" : r.getLastName())).trim())
                .email(r.getEmail())
                .formationTitle(r.getBootcampTitle())
                .sessionName(r.getSessionName())
                .installmentNumber(p.getInstallmentNumber())
                .installmentCount(p.getInstallmentCount())
                .amount(p.getAmount())
                .currency(p.getCurrency())
                .dueDate(p.getDueDate())
                .daysOverdue(standing.daysOverdue(p, today))
                .suspended(enforced)
                .build();
    }
}
