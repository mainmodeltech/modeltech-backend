package com.modeltech.datamasteryhub.modules.auth.repository;

import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Lecture des jours d'activité ({@code learner_activity_days}), écrits par {@code LearnerActivityService}. */
@org.springframework.stereotype.Repository
public interface LearnerActivityRepository extends Repository<Learner, UUID> {

    interface DayCount {
        String getLearnerId();

        long getDays();
    }

    /** Nombre de jours d'activité par apprenant (les apprenants sans jour ne figurent pas dans le résultat). */
    @Query(value = """
            SELECT CAST(learner_id AS VARCHAR) AS learnerId, COUNT(*) AS days
              FROM learner_activity_days WHERE learner_id IN (:ids) GROUP BY learner_id
            """, nativeQuery = true)
    List<DayCount> countDaysByLearner(@Param("ids") Collection<UUID> ids);

    /** Jours d'activité d'un apprenant depuis {@code from}, au format ISO (aaaa-mm-jj), du plus ancien au plus récent. */
    @Query(value = """
            SELECT CAST(day AS VARCHAR) FROM learner_activity_days
             WHERE learner_id = :id AND day >= :from ORDER BY day
            """, nativeQuery = true)
    List<String> isoDaysSince(@Param("id") UUID id, @Param("from") LocalDate from);
}
