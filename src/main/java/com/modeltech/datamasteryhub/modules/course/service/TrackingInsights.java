package com.modeltech.datamasteryhub.modules.course.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Règles de lecture du suivi d'une cohorte, sans accès aux données : où en est un apprenant (segment), et
 * depuis quand n'a-t-on plus de nouvelles. Les seuils sont ceux du produit (réglables dans {@code app.tracking.*}),
 * jamais décidés par l'écran.
 */
public final class TrackingInsights {

    private TrackingInsights() {}

    /** Où en est un apprenant, du point de vue de l'équipe. */
    public enum Segment {
        /** Son accès n'est pas encore ouvert (cohorte à venir). */
        WAITING,
        /** Accès ouvert, mais aucune leçon touchée. */
        NOT_STARTED,
        /** Actif récemment. */
        ACTIVE,
        /** Plus de nouvelles depuis un moment : à surveiller. */
        SLOWING,
        /** Plus de nouvelles depuis longtemps : à relancer. */
        DROPPED,
        /** Toutes les leçons terminées. */
        COMPLETED
    }

    /** Délais au-delà desquels un apprenant n'est plus « actif » puis est « décroché ». */
    public record Thresholds(Duration active, Duration slowing) {
        public static Thresholds of(int activeHours, int slowingDays) {
            return new Thresholds(Duration.ofHours(Math.max(1, activeHours)), Duration.ofDays(Math.max(1, slowingDays)));
        }
    }

    /**
     * @param accessOpen   la date d'ouverture de son accès est passée
     * @param started      au moins une leçon touchée (ouverte, commencée ou terminée)
     * @param finished     toutes les leçons terminées
     * @param lastActivity dernier signe de vie connu (connexion, session, leçon, quiz), nul si jamais vu
     */
    public static Segment segment(boolean accessOpen, boolean started, boolean finished,
                                  LocalDateTime lastActivity, LocalDateTime now, Thresholds thresholds) {
        if (finished) return Segment.COMPLETED;
        if (!accessOpen) return Segment.WAITING;
        if (!started) return Segment.NOT_STARTED;
        if (lastActivity == null) return Segment.DROPPED;
        Duration silence = Duration.between(lastActivity, now);
        if (silence.compareTo(thresholds.active()) <= 0) return Segment.ACTIVE;
        if (silence.compareTo(thresholds.slowing()) <= 0) return Segment.SLOWING;
        return Segment.DROPPED;
    }

    /** La plus récente des dates connues, ou null s'il n'y en a aucune. */
    public static LocalDateTime latest(LocalDateTime... dates) {
        LocalDateTime best = null;
        for (LocalDateTime d : dates) {
            if (d != null && (best == null || d.isAfter(best))) best = d;
        }
        return best;
    }

    /** Moyenne arrondie des meilleures notes par quiz, ou null sans note ({@code bestByQuiz} : quiz → meilleure note). */
    public static Integer average(Map<UUID, Integer> bestByQuiz) {
        if (bestByQuiz == null || bestByQuiz.isEmpty()) return null;
        return (int) Math.round(bestByQuiz.values().stream().mapToInt(Integer::intValue).average().orElse(0));
    }

    /** Pourcentage entier, 0 si le total est nul. */
    public static int percent(int part, int total) {
        return total <= 0 ? 0 : (int) Math.round(part * 100.0 / total);
    }

    /** État du certificat vu par l'équipe : délivré, à valider, prêt, à risque (fin de session proche) ou en attente. */
    public static String certificateState(boolean issued, boolean awaitingValidation, boolean ready, boolean endingSoon) {
        return issued ? "ISSUED" : awaitingValidation ? "TO_VALIDATE" : ready ? "READY" : endingSoon ? "AT_RISK" : "PENDING";
    }
}
