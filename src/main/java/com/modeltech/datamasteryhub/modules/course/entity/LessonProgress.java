package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Avancement d'un apprenant dans une leçon. */
@Entity
@Table(name = "lesson_progress")
@Getter @Setter @NoArgsConstructor
public class LessonProgress extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "learner_id", nullable = false, updatable = false)
    private Learner learner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lesson_id", nullable = false, updatable = false)
    private CourseLesson lesson;

    @Column(nullable = false)
    private boolean completed;

    @Column(name = "position_seconds", nullable = false)
    private int positionSeconds;

    /** Date de fin de la leçon : posée au premier passage à « terminée », effacée si la leçon est rouverte. */
    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** Marque la leçon terminée (ou non) en conservant la date de fin d'origine. */
    public void applyCompleted(boolean done, LocalDateTime now) {
        this.completed = done;
        if (!done) this.completedAt = null;
        else if (this.completedAt == null) this.completedAt = now;
    }
}
