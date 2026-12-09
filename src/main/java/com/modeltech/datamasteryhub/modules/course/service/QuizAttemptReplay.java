package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.entity.QuizAttempt;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Relit une tentative rendue, question par question : réussie, ratée, sans réponse, ou non notée.
 *
 * <p>Deux sources de vérité, par ordre de confiance :
 * <ol>
 *   <li><b>EXACT</b> : l'instantané enregistré au rendu ({@code correct_choices}, V56). Fidèle même si la banque a changé depuis.</li>
 *   <li><b>RECONSTRUCTED</b> : tentative antérieure à V56. On recalcule sur la banque actuelle, puis on <b>contrôle</b> le résultat
 *       contre le nombre de bonnes réponses et la note enregistrés. Si l'un des deux ne retombe pas, la banque a changé depuis :
 *       le détail serait faux, on le déclare <b>UNAVAILABLE</b> plutôt que d'afficher une réponse inexacte.</li>
 * </ol>
 * Pure (aucun accès base) : testable directement.
 */
public final class QuizAttemptReplay {

    public enum Quality { EXACT, RECONSTRUCTED, UNAVAILABLE }

    public enum Outcome { CORRECT, WRONG, UNANSWERED, NOT_GRADED }

    /** Une question d'une tentative. {@code correctChoiceId} est null pour une question non notée ou sans bonne réponse connue. */
    public record Item(UUID questionId, UUID chosenChoiceId, UUID correctChoiceId, Outcome outcome) {
        public boolean graded() {
            return outcome != Outcome.NOT_GRADED;
        }
    }

    /** {@code items} est vide quand la qualité est UNAVAILABLE. */
    public record Result(Quality quality, List<Item> items, int correctCount, int gradedCount) {
        public boolean usable() {
            return quality != Quality.UNAVAILABLE;
        }
    }

    private QuizAttemptReplay() {
    }

    /**
     * @param liveCorrect       question → bonne réponse actuelle (questions non supprimées seulement)
     * @param liveQuestionIds   questions non supprimées de la banque actuelle
     */
    public static Result replay(QuizAttempt attempt, Map<UUID, UUID> liveCorrect, Set<UUID> liveQuestionIds) {
        Map<String, String> answers = attempt.getAnswers() == null ? Map.of() : attempt.getAnswers();
        List<Item> items = new ArrayList<>();
        int correct = 0;
        int graded = 0;

        Map<String, String> snapshot = attempt.getCorrectChoices();
        for (String raw : attempt.getQuestionIds()) {
            UUID questionId = UUID.fromString(raw);
            boolean gradedHere;
            UUID right;
            if (snapshot != null) {
                gradedHere = snapshot.containsKey(raw);
                right = gradedHere && snapshot.get(raw) != null ? UUID.fromString(snapshot.get(raw)) : null;
            } else {
                gradedHere = liveQuestionIds.contains(questionId);
                right = gradedHere ? liveCorrect.get(questionId) : null;
            }
            String chosenRaw = answers.get(raw);
            UUID chosen = chosenRaw == null ? null : UUID.fromString(chosenRaw);

            if (!gradedHere) {
                items.add(new Item(questionId, chosen, null, Outcome.NOT_GRADED));
                continue;
            }
            graded++;
            Outcome outcome = chosen == null ? Outcome.UNANSWERED
                    : (chosen.equals(right) ? Outcome.CORRECT : Outcome.WRONG);
            if (outcome == Outcome.CORRECT) correct++;
            items.add(new Item(questionId, chosen, right, outcome));
        }

        if (snapshot != null) return new Result(Quality.EXACT, items, correct, graded);

        // Reconstitution : valable seulement si elle retombe sur ce qui a été enregistré au rendu.
        boolean matchesCount = attempt.getCorrectCount() != null && attempt.getCorrectCount() == correct;
        boolean matchesScore = graded > 0 && attempt.getScore() != null
                && attempt.getScore() == (int) Math.round(correct * 100.0 / graded);
        return matchesCount && matchesScore
                ? new Result(Quality.RECONSTRUCTED, items, correct, graded)
                : new Result(Quality.UNAVAILABLE, List.of(), correct, graded);
    }
}
