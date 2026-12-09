package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.entity.QuizAttempt;
import com.modeltech.datamasteryhub.modules.course.service.QuizAttemptReplay.Outcome;
import com.modeltech.datamasteryhub.modules.course.service.QuizAttemptReplay.Quality;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class QuizAttemptReplayTest {

    private final UUID q1 = UUID.randomUUID(), q2 = UUID.randomUUID(), q3 = UUID.randomUUID();
    private final UUID a1 = UUID.randomUUID(), b1 = UUID.randomUUID();
    private final UUID a2 = UUID.randomUUID(), b2 = UUID.randomUUID();
    private final UUID a3 = UUID.randomUUID();

    private QuizAttempt attempt(Map<String, String> answers, Map<String, String> snapshot, int correct, int score) {
        QuizAttempt a = new QuizAttempt();
        a.setQuestionIds(List.of(q1.toString(), q2.toString(), q3.toString()));
        a.setAnswers(answers);
        a.setCorrectChoices(snapshot);
        a.setCorrectCount(correct);
        a.setScore(score);
        return a;
    }

    @Test
    void snapshotGivesExactDetailEvenIfTheBankChangedAfterwards() {
        Map<String, String> answers = new LinkedHashMap<>();
        answers.put(q1.toString(), a1.toString());   // juste à l'époque
        answers.put(q2.toString(), b2.toString());   // faux à l'époque
        // q3 sans réponse
        Map<String, String> snapshot = new LinkedHashMap<>();
        snapshot.put(q1.toString(), a1.toString());
        snapshot.put(q2.toString(), a2.toString());
        snapshot.put(q3.toString(), a3.toString());

        // La banque a changé : la bonne réponse de q1 est devenue b1, q3 a été supprimée
        var r = QuizAttemptReplay.replay(attempt(answers, snapshot, 1, 33),
                Map.of(q1, b1, q2, a2), Set.of(q1, q2));

        assertThat(r.quality()).isEqualTo(Quality.EXACT);
        assertThat(r.correctCount()).isEqualTo(1);
        assertThat(r.gradedCount()).isEqualTo(3);
        assertThat(r.items()).extracting(QuizAttemptReplay.Item::outcome)
                .containsExactly(Outcome.CORRECT, Outcome.WRONG, Outcome.UNANSWERED);
    }

    @Test
    void legacyAttemptIsReconstructedWhenItMatchesTheStoredScore() {
        Map<String, String> answers = Map.of(q1.toString(), a1.toString(), q2.toString(), b2.toString(), q3.toString(), a3.toString());
        var r = QuizAttemptReplay.replay(attempt(answers, null, 2, 67),
                Map.of(q1, a1, q2, a2, q3, a3), Set.of(q1, q2, q3));
        assertThat(r.quality()).isEqualTo(Quality.RECONSTRUCTED);
        assertThat(r.correctCount()).isEqualTo(2);
    }

    @Test
    void legacyAttemptIsDeclaredUnavailableWhenTheBankNoLongerMatches() {
        Map<String, String> answers = Map.of(q1.toString(), a1.toString(), q2.toString(), a2.toString(), q3.toString(), a3.toString());
        // Stocké : 3/3. Mais la bonne réponse de q1 a changé depuis → le recalcul donnerait 2/3, donc faux.
        var r = QuizAttemptReplay.replay(attempt(answers, null, 3, 100),
                Map.of(q1, b1, q2, a2, q3, a3), Set.of(q1, q2, q3));
        assertThat(r.quality()).isEqualTo(Quality.UNAVAILABLE);
        assertThat(r.items()).isEmpty();
        assertThat(r.usable()).isFalse();
    }

    @Test
    void legacyAttemptWithADeletedQuestionIsUnavailableRatherThanWrong() {
        Map<String, String> answers = Map.of(q1.toString(), a1.toString(), q2.toString(), a2.toString(), q3.toString(), a3.toString());
        // q3 supprimée depuis : le recalcul donne 2/2 = 100 %, la note stockée est 100 % sur 3 → le compte (2 ≠ 3) ne colle pas
        var r = QuizAttemptReplay.replay(attempt(answers, null, 3, 100),
                Map.of(q1, a1, q2, a2), Set.of(q1, q2));
        assertThat(r.quality()).isEqualTo(Quality.UNAVAILABLE);
    }

    @Test
    void questionWithoutAnyCorrectChoiceIsGradedAsNotCorrect() {
        Map<String, String> snapshot = new LinkedHashMap<>();
        snapshot.put(q1.toString(), null);
        snapshot.put(q2.toString(), a2.toString());
        snapshot.put(q3.toString(), a3.toString());
        var r = QuizAttemptReplay.replay(attempt(Map.of(q1.toString(), a1.toString()), snapshot, 0, 0),
                Map.of(), Set.of());
        assertThat(r.items().get(0).outcome()).isEqualTo(Outcome.WRONG);
        assertThat(r.items().get(0).correctChoiceId()).isNull();
    }

    @Test
    void questionAbsentFromTheSnapshotIsNotGraded() {
        Map<String, String> snapshot = Map.of(q1.toString(), a1.toString(), q2.toString(), a2.toString());
        var r = QuizAttemptReplay.replay(attempt(Map.of(q3.toString(), a3.toString()), snapshot, 0, 0), Map.of(), Set.of());
        assertThat(r.items().get(2).outcome()).isEqualTo(Outcome.NOT_GRADED);
        assertThat(r.gradedCount()).isEqualTo(2);
    }
}
