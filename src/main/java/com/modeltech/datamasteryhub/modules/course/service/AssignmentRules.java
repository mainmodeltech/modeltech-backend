package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.CourseContentPayload;
import com.modeltech.datamasteryhub.modules.course.entity.CourseLesson;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentKind;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Règles des leçons de type {@link LessonType#ASSIGNMENT} (travail à rendre) : forme des réglages reçus de l'éditeur,
 * limite par module, et recopie vers / depuis la leçon. Regroupées ici pour que l'enregistrement du programme
 * ({@code CourseContentServiceImpl}) n'ait pas à connaître le détail de ce type de leçon.
 *
 * <p>Sans état : aucune dépendance, testable sans contexte Spring.
 */
public final class AssignmentRules {

    /** Un module peut avoir 0 à 4 travaux (brouillons compris : ils comptent, pour qu'une publication ne dépasse jamais). */
    public static final int MAX_PER_MODULE = 4;

    private AssignmentRules() {
    }

    /** Contrôle les leçons d'un module : au plus {@link #MAX_PER_MODULE} travaux, chacun bien formé. */
    public static void validateModule(List<CourseContentPayload.LessonItem> lessons) {
        long count = lessons.stream().filter(l -> l.getType() == LessonType.ASSIGNMENT).count();
        if (count > MAX_PER_MODULE) {
            throw bad("Un module ne peut pas avoir plus de " + MAX_PER_MODULE + " travaux pratiques (" + count + " reçus).");
        }
        lessons.forEach(AssignmentRules::validate);
    }

    /**
     * Réglages normalisés d'une leçon : l'objet {@code assignment} pour un travail, {@code null} pour tout autre type
     * (les réglages reçus sur une autre leçon sont ignorés, jamais enregistrés).
     */
    public static CourseContentPayload.Assignment validate(CourseContentPayload.LessonItem lesson) {
        if (lesson.getType() != LessonType.ASSIGNMENT) return null;
        CourseContentPayload.Assignment a = lesson.getAssignment();
        String title = lesson.getTitle();
        AssignmentKind kind = a == null || a.getKind() == null ? AssignmentKind.TP : a.getKind();

        Integer amount = a == null ? null : a.getDueAmount();
        AssignmentDueUnit unit = a == null ? null : a.getDueUnit();
        if ((amount == null) != (unit == null)) {
            throw bad("Le délai du travail « " + title + " » est incomplet : indiquez la durée et l'unité, ou laissez les deux vides.");
        }
        if (amount != null) {
            if (amount < 1 || amount > unit.maxAmount()) {
                throw bad("Le délai du travail « " + title + " » doit être compris entre 1 et " + unit.maxAmount()
                        + (unit == AssignmentDueUnit.HOURS ? " heures." : " jours."));
            }
        }
        return CourseContentPayload.Assignment.builder()
                .kind(kind)
                .dueAmount(amount)
                .dueUnit(unit)
                .required(a != null && Boolean.TRUE.equals(a.getRequired()))
                .build();
    }

    /** Mêmes réglages (type, délai, caractère obligatoire) ? Sert aux propositions de formateur, qui ne règlent pas un travail en ligne. */
    public static boolean sameSettings(CourseContentPayload.Assignment a, CourseContentPayload.Assignment b) {
        AssignmentKind kindA = a == null || a.getKind() == null ? AssignmentKind.TP : a.getKind();
        AssignmentKind kindB = b == null || b.getKind() == null ? AssignmentKind.TP : b.getKind();
        return kindA == kindB
                && java.util.Objects.equals(a == null ? null : a.getDueAmount(), b == null ? null : b.getDueAmount())
                && java.util.Objects.equals(a == null ? null : a.getDueUnit(), b == null ? null : b.getDueUnit())
                && (a != null && Boolean.TRUE.equals(a.getRequired())) == (b != null && Boolean.TRUE.equals(b.getRequired()));
    }

    /** Recopie les réglages sur la leçon (les efface pour un autre type : la base l'exige). */
    public static void apply(CourseLesson lesson, CourseContentPayload.LessonItem payload) {
        CourseContentPayload.Assignment a = validate(payload);
        lesson.setAssignmentKind(a == null ? null : a.getKind());
        lesson.setAssignmentDueAmount(a == null ? null : a.getDueAmount());
        lesson.setAssignmentDueUnit(a == null ? null : a.getDueUnit());
        lesson.setAssignmentRequired(a != null && Boolean.TRUE.equals(a.getRequired()));
    }

    /** Réglages d'une leçon tels que livrés par l'API ; {@code null} pour un autre type que ASSIGNMENT. */
    public static CourseContentPayload.Assignment toPayload(CourseLesson lesson) {
        if (lesson.getType() != LessonType.ASSIGNMENT) return null;
        return CourseContentPayload.Assignment.builder()
                .kind(lesson.getAssignmentKind())
                .dueAmount(lesson.getAssignmentDueAmount())
                .dueUnit(lesson.getAssignmentDueUnit())
                .required(lesson.isAssignmentRequired())
                .build();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
