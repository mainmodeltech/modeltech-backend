package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.entity.CourseConfig;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentSubmissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Travaux validés par apprenant, pour la condition « travaux validés » du certificat. Ne lit rien (et renvoie une table vide)
 * quand la formation n'a pas activé cette option : les écrans de suivi ne paient rien pour une règle qu'ils n'appliquent pas.
 */
@Component
@RequiredArgsConstructor
public class AssignmentCertificateFacts {

    private final AssignmentSubmissionRepository submissionRepository;

    /** Pour chaque apprenant, les leçons « travail à rendre » dont la correction est « validé ». */
    public Map<UUID, Set<UUID>> validatedBy(CourseConfig config, Collection<UUID> learnerIds) {
        Map<UUID, Set<UUID>> out = new HashMap<>();
        if (!config.isAssignmentsValidated() || learnerIds.isEmpty()) return out;
        for (Object[] row : submissionRepository.findValidatedByLearners(learnerIds)) {
            out.computeIfAbsent((UUID) row[0], k -> new HashSet<>()).add((UUID) row[1]);
        }
        return out;
    }

    public Set<UUID> validatedOf(CourseConfig config, UUID learnerId) {
        return validatedBy(config, java.util.List.of(learnerId)).getOrDefault(learnerId, Set.of());
    }
}
