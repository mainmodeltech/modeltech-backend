package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** Retour du correcteur sur un dépôt : décision (validé / à reprendre) et commentaire. Ajout seul, sans note chiffrée. */
@Entity
@Table(name = "assignment_feedback")
@Getter @Setter @NoArgsConstructor
public class AssignmentFeedback extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "deposit_id", nullable = false, updatable = false)
    private AssignmentDeposit deposit;

    /** {@link AssignmentStatus#VALIDATED} ou {@link AssignmentStatus#CHANGES_REQUESTED}. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private AssignmentStatus decision;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String message;

    @Column(name = "author_name", nullable = false, updatable = false)
    private String authorName;

    @Column(name = "author_role", nullable = false, updatable = false, length = 100)
    private String authorRole;
}
