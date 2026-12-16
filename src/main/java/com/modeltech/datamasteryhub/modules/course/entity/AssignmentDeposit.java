package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Un dépôt d'un travail : le 1er rendu, puis chaque reprise. Brouillon tant que {@code submittedAt} est nul. */
@Entity
@Table(name = "assignment_deposits")
@Getter @Setter @NoArgsConstructor
public class AssignmentDeposit extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false, updatable = false)
    private AssignmentSubmission submission;

    /** 1 = premier dépôt, 2 = première reprise… */
    @Column(nullable = false, updatable = false)
    private int number;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    /** Rendu après l'échéance (évalué au premier dépôt seulement). */
    @Column(nullable = false)
    private boolean late;

    @Column(length = 2000)
    private String note;

    public boolean isDraft() {
        return submittedAt == null;
    }
}
