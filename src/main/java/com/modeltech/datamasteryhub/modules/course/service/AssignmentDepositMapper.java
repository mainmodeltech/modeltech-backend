package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentDeposit;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFeedback;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFile;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentDepositRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentFeedbackRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentFileRepository;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Dépôts d'un travail tels que les voient l'apprenant et le correcteur : mêmes fichiers (liens signés de courte durée, jamais de clé
 * de stockage) et mêmes retours. Seul le brouillon change : l'apprenant le voit, le correcteur non.
 */
@Component
@RequiredArgsConstructor
public class AssignmentDepositMapper {

    private final AssignmentDepositRepository depositRepository;
    private final AssignmentFileRepository fileRepository;
    private final AssignmentFeedbackRepository feedbackRepository;
    private final StorageService storageService;

    /** Dépôts du plus ancien au plus récent. {@code includeDraft} = false : seulement ce qui a été rendu. */
    public List<AssignmentPayloads.Deposit> deposits(AssignmentSubmission submission, boolean includeDraft) {
        List<AssignmentDeposit> deposits = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(submission.getId())
                .stream().filter(d -> includeDraft || !d.isDraft()).toList();
        if (deposits.isEmpty()) return List.of();
        List<UUID> ids = deposits.stream().map(AssignmentDeposit::getId).toList();

        Map<UUID, List<AssignmentFile>> files = fileRepository.findAllByDepositIdInAndIsDeletedFalseOrderByCreatedAtAsc(ids).stream()
                .collect(Collectors.groupingBy(f -> f.getDeposit().getId()));
        Map<UUID, List<AssignmentFeedback>> feedback = feedbackRepository.findAllByDepositIdInAndIsDeletedFalseOrderByCreatedAtAsc(ids).stream()
                .collect(Collectors.groupingBy(f -> f.getDeposit().getId()));

        return deposits.stream().map(d -> AssignmentPayloads.Deposit.builder()
                .number(d.getNumber())
                .submittedAt(d.getSubmittedAt())
                .late(d.isLate())
                .note(d.getNote())
                .files(files.getOrDefault(d.getId(), List.of()).stream().map(f -> AssignmentPayloads.FileItem.builder()
                        .id(f.getId().toString())
                        .name(f.getName())
                        .sizeLabel(AssignmentPolicy.sizeLabel(f.getSizeBytes()))
                        .uploadedAt(f.getCreatedAt())
                        .downloadUrl(storageService.presignedGetUrl(f.getObjectKey(), AssignmentPolicy.DOWNLOAD_LINK_MINUTES))
                        .build()).toList())
                .feedback(feedback.getOrDefault(d.getId(), List.of()).stream().map(f -> AssignmentPayloads.FeedbackItem.builder()
                        .id(f.getId().toString())
                        .authorName(f.getAuthorName())
                        .authorRole(f.getAuthorRole())
                        .decision(f.getDecision().name())
                        .message(f.getMessage())
                        .createdAt(f.getCreatedAt())
                        .build()).toList())
                .build()).toList();
    }
}
