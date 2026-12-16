package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Travail d'un apprenant : une ligne par (leçon ASSIGNMENT, apprenant), créée à la première ouverture. */
@Entity
@Table(name = "assignment_submissions")
@Getter @Setter @NoArgsConstructor
public class AssignmentSubmission extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id", nullable = false, updatable = false)
    private CourseLesson lesson;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "learner_id", nullable = false, updatable = false)
    private Learner learner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AssignmentStatus status = AssignmentStatus.OPENED;

    /** Première ouverture : point de départ du délai. */
    @Column(name = "started_at", nullable = false, updatable = false)
    private LocalDateTime startedAt;

    /** Échéance figée à l'ouverture ; nulle = sans échéance. */
    @Column(name = "due_at", updatable = false)
    private LocalDateTime dueAt;

    /** Rappel « il vous reste moins de 24 h » déjà envoyé : il ne part qu'une fois par travail. */
    @Column(name = "due_reminder_sent_at")
    private LocalDateTime dueReminderSentAt;
}
