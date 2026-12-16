package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.CourseContentPayload;
import com.modeltech.datamasteryhub.modules.course.entity.CourseLesson;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentKind;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssignmentRulesTest {

    private static CourseContentPayload.LessonItem lesson(LessonType type, CourseContentPayload.Assignment assignment) {
        return CourseContentPayload.LessonItem.builder().title("Leçon").type(type).assignment(assignment).build();
    }

    private static CourseContentPayload.Assignment settings(Integer amount, AssignmentDueUnit unit, Boolean required) {
        return CourseContentPayload.Assignment.builder().kind(AssignmentKind.EXERCICE).dueAmount(amount).dueUnit(unit).required(required).build();
    }

    @Test
    void aWorkWithoutSettings_getsTheDefaults() {
        CourseContentPayload.Assignment a = AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, null));
        assertThat(a.getKind()).isEqualTo(AssignmentKind.TP);
        assertThat(a.getDueAmount()).isNull();
        assertThat(a.getDueUnit()).isNull();
        assertThat(a.getRequired()).isFalse();
    }

    @Test
    void anotherType_hasNoSettings_evenIfSomeWereSent() {
        assertThat(AssignmentRules.validate(lesson(LessonType.VIDEO, settings(3, AssignmentDueUnit.DAYS, true)))).isNull();
    }

    @Test
    void theDelayBoundsDependOnTheUnit() {
        assertThat(AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(720, AssignmentDueUnit.HOURS, false))).getDueAmount()).isEqualTo(720);
        assertThat(AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(180, AssignmentDueUnit.DAYS, false))).getDueAmount()).isEqualTo(180);
        assertThatThrownBy(() -> AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(721, AssignmentDueUnit.HOURS, false))))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(181, AssignmentDueUnit.DAYS, false))))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(0, AssignmentDueUnit.DAYS, false))))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void theDelayIsAllOrNothing() {
        assertThatThrownBy(() -> AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(2, null, false))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("incomplet");
        assertThatThrownBy(() -> AssignmentRules.validate(lesson(LessonType.ASSIGNMENT, settings(null, AssignmentDueUnit.DAYS, false))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("incomplet");
    }

    @Test
    void aModuleHoldsAtMostFourWorks_otherLessonsDoNotCount() {
        List<CourseContentPayload.LessonItem> lessons = new ArrayList<>();
        for (int i = 0; i < 4; i++) lessons.add(lesson(LessonType.ASSIGNMENT, null));
        for (int i = 0; i < 20; i++) lessons.add(lesson(LessonType.VIDEO, null));
        AssignmentRules.validateModule(lessons);   // 4 travaux : accepté

        lessons.add(lesson(LessonType.ASSIGNMENT, null));
        assertThatThrownBy(() -> AssignmentRules.validateModule(lessons))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("4");
    }

    @Test
    void applyAndToPayload_roundTrip_andClearTheSettingsOfAnotherType() {
        CourseLesson entity = new CourseLesson();
        entity.setType(LessonType.ASSIGNMENT);
        AssignmentRules.apply(entity, lesson(LessonType.ASSIGNMENT, settings(2, AssignmentDueUnit.DAYS, true)));
        CourseContentPayload.Assignment out = AssignmentRules.toPayload(entity);
        assertThat(out.getKind()).isEqualTo(AssignmentKind.EXERCICE);
        assertThat(out.getDueAmount()).isEqualTo(2);
        assertThat(out.getDueUnit()).isEqualTo(AssignmentDueUnit.DAYS);
        assertThat(out.getRequired()).isTrue();

        entity.setType(LessonType.VIDEO);
        AssignmentRules.apply(entity, lesson(LessonType.VIDEO, null));
        assertThat(entity.getAssignmentKind()).isNull();
        assertThat(entity.getAssignmentDueAmount()).isNull();
        assertThat(entity.isAssignmentRequired()).isFalse();
        assertThat(AssignmentRules.toPayload(entity)).isNull();
    }
}
