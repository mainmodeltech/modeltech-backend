package com.modeltech.datamasteryhub.modules.auth.service;

import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Enregistre les signes de vie d'un apprenant : {@code learners.last_seen_at} et un jour d'activité
 * ({@code learner_activity_days}). Appelé à la connexion, au rafraîchissement de la session (toutes les quelques
 * minutes tant que l'apprenant est actif), à chaque avancement de leçon et de quiz.
 *
 * <p>Écriture économe : une seule requête conditionnelle, sans charger l'entité, et au plus une écriture par
 * apprenant toutes les {@link #THROTTLE_MINUTES} minutes.
 */
@Service
@RequiredArgsConstructor
public class LearnerActivityService {

    /** Intervalle minimal entre deux écritures pour un même apprenant. */
    static final long THROTTLE_MINUTES = 2;

    private final LearnerRepository learnerRepository;

    @PersistenceContext
    private EntityManager em;

    @Value("${app.timezone:Africa/Dakar}")
    private String timezone;

    /** Note que l'apprenant est actif maintenant. Sans effet si l'identifiant est nul. */
    @Transactional
    public void touch(UUID learnerId) {
        touch(learnerId, LocalDateTime.now(ZoneId.of(timezone)));
    }

    @Transactional
    public void touch(UUID learnerId, LocalDateTime now) {
        if (learnerId == null) return;
        int updated = learnerRepository.touchSeen(learnerId, now, now.minusMinutes(THROTTLE_MINUTES));
        if (updated == 0) return; // vu à l'instant : rien à écrire
        LocalDate day = now.toLocalDate();
        em.createNativeQuery("""
                INSERT INTO learner_activity_days (learner_id, day, first_at, last_at)
                VALUES (:id, :day, :now, :now)
                ON CONFLICT (learner_id, day) DO UPDATE SET last_at = EXCLUDED.last_at
                """)
                .setParameter("id", learnerId)
                .setParameter("day", day)
                .setParameter("now", now)
                .executeUpdate();
    }
}
