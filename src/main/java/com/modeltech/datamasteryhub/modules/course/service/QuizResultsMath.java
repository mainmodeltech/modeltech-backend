package com.modeltech.datamasteryhub.modules.course.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Calculs purs des résultats de quiz (moyenne, médiane, tranches, alertes) : testables sans base. */
public final class QuizResultsMath {

    /** Nombre minimal de réponses avant qu'une question puisse être signalée : en dessous, la statistique ne veut rien dire. */
    public static final int MIN_SAMPLE = 5;
    /** « Difficile » : moins de la moitié des réponses sont justes. */
    public static final int HARD_BELOW = 50;
    /** « Très facile » : presque tout le monde répond juste. */
    public static final int EASY_ABOVE = 95;
    /** Tranches de notes : 0-19, 20-39, 40-59, 60-79, 80-100. */
    public static final int BUCKETS = 5;

    public static final String HARD = "HARD";
    public static final String EASY = "EASY";
    public static final String SUSPECT = "SUSPECT";

    private QuizResultsMath() {
    }

    public static Integer average(Collection<Integer> scores) {
        if (scores.isEmpty()) return null;
        return (int) Math.round(scores.stream().mapToInt(Integer::intValue).average().orElse(0));
    }

    /** Médiane arrondie à l'entier ; pour un nombre pair de notes, moyenne des deux du milieu. */
    public static Integer median(Collection<Integer> scores) {
        if (scores.isEmpty()) return null;
        List<Integer> sorted = new ArrayList<>(scores);
        sorted.sort(Integer::compare);
        int n = sorted.size();
        if (n % 2 == 1) return sorted.get(n / 2);
        return (int) Math.round((sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0);
    }

    /** Effectifs par tranche de 20 points ; une note de 100 tombe dans la dernière tranche. */
    public static List<Integer> distribution(Collection<Integer> scores) {
        int[] counts = new int[BUCKETS];
        for (Integer s : scores) {
            if (s == null) continue;
            counts[Math.min(BUCKETS - 1, Math.max(0, s / 20))]++;
        }
        List<Integer> out = new ArrayList<>(BUCKETS);
        for (int c : counts) out.add(c);
        return out;
    }

    public static Integer successRate(int correct, int asked) {
        return asked == 0 ? null : (int) Math.round(correct * 100.0 / asked);
    }

    /**
     * Alerte sur une question, ou null.
     *
     * @param topWrongCount nombre de réponses sur la mauvaise réponse la plus choisie
     */
    public static String flag(int asked, int correct, int topWrongCount) {
        if (asked < MIN_SAMPLE) return null;
        // Une mauvaise réponse qui attire plus de monde que la bonne, et la moitié de toutes les réponses : le corrigé est peut-être faux
        if (topWrongCount > correct && topWrongCount * 2 >= asked) return SUSPECT;
        int rate = successRate(correct, asked);
        if (rate < HARD_BELOW) return HARD;
        if (rate > EASY_ABOVE) return EASY;
        return null;
    }
}
