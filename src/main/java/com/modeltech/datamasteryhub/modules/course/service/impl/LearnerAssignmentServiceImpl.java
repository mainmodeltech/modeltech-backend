package com.modeltech.datamasteryhub.modules.course.service.impl;

import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.service.LearnerActivityService;
import com.modeltech.datamasteryhub.modules.course.dto.AssignmentPayloads;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentDeposit;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentFile;
import com.modeltech.datamasteryhub.modules.course.entity.AssignmentSubmission;
import com.modeltech.datamasteryhub.modules.course.entity.CourseLesson;
import com.modeltech.datamasteryhub.modules.course.entity.LessonProgress;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonStatus;
import com.modeltech.datamasteryhub.modules.course.enums.LessonType;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentDepositRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentFileRepository;
import com.modeltech.datamasteryhub.modules.course.repository.AssignmentSubmissionRepository;
import com.modeltech.datamasteryhub.modules.course.repository.CourseLessonRepository;
import com.modeltech.datamasteryhub.modules.course.repository.LessonProgressRepository;
import com.modeltech.datamasteryhub.modules.course.service.AssignmentPolicy;
import com.modeltech.datamasteryhub.modules.course.service.CertificateService;
import com.modeltech.datamasteryhub.modules.course.service.LearnerAccess;
import com.modeltech.datamasteryhub.modules.course.service.LearnerAssignmentService;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Travaux à rendre, côté apprenant. Le serveur est seul juge : accès à la formation (inscription ouverte, non suspendue),
 * déblocage séquentiel du module, leçon publiée, travail ouvert avant tout dépôt.
 *
 * <p>Rendre un travail le marque « terminé » dans la progression : c'est ce qui fait avancer un module dont le travail est
 * obligatoire (règle du PO : « obligatoire » = rendu déposé, pas forcément validé).
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class LearnerAssignmentServiceImpl implements LearnerAssignmentService {

    private final CourseLessonRepository lessonRepository;
    private final AssignmentSubmissionRepository submissionRepository;
    private final AssignmentDepositRepository depositRepository;
    private final AssignmentFileRepository fileRepository;
    private final LessonProgressRepository progressRepository;
    private final LearnerAccess access;
    private final StorageService storageService;
    private final LearnerActivityService learnerActivity;
    private final CertificateService certificateService;

    private record Context(Learner learner, CourseLesson lesson) {}

    // =========================================================================
    //  LECTURE
    // =========================================================================

    @Override
    public AssignmentPayloads.Overview getOverview(String learnerEmail, UUID lessonId) {
        Context ctx = open(learnerEmail, lessonId);
        return overview(ctx.lesson(), submissionOf(ctx).orElse(null));
    }

    // =========================================================================
    //  OUVERTURE, DÉPÔT, RENDU
    // =========================================================================

    @Override
    @Transactional
    public AssignmentPayloads.Overview start(String learnerEmail, UUID lessonId) {
        Context ctx = open(learnerEmail, lessonId);
        AssignmentSubmission submission = submissionOf(ctx).orElseGet(() -> {
            LocalDateTime now = now();
            AssignmentSubmission created = new AssignmentSubmission();
            created.setLesson(ctx.lesson());
            created.setLearner(ctx.learner());
            created.setStatus(AssignmentStatus.OPENED);
            created.setStartedAt(now);
            created.setDueAt(AssignmentPolicy.dueAt(now, ctx.lesson().getAssignmentDueAmount(), ctx.lesson().getAssignmentDueUnit()));
            log.info("Travail {} ouvert par l'apprenant {} (échéance : {})", lessonId, ctx.learner().getId(), created.getDueAt());
            return submissionRepository.save(created);
        });
        learnerActivity.touch(ctx.learner().getId());
        return overview(ctx.lesson(), submission);
    }

    @Override
    @Transactional
    public AssignmentPayloads.Overview uploadFile(String learnerEmail, UUID lessonId, MultipartFile file) {
        Context ctx = open(learnerEmail, lessonId);
        AssignmentSubmission submission = requireEditable(ctx);
        AssignmentDeposit draft = currentDraft(submission);
        if (fileRepository.countByDepositIdAndIsDeletedFalse(draft.getId()) >= AssignmentPolicy.MAX_FILES_PER_DEPOSIT) {
            throw conflict(AssignmentPolicy.MAX_FILES_PER_DEPOSIT + " fichiers maximum : supprimez-en un avant d'en ajouter.");
        }

        StorageService.UploadResult stored = storageService.uploadDocument(
                file, "assignments/" + lessonId, AssignmentPolicy.ACCEPTED_EXTENSIONS,
                AssignmentPolicy.MAX_FILE_MB * 1024L * 1024L);

        AssignmentFile saved = new AssignmentFile();
        saved.setDeposit(draft);
        saved.setName(AssignmentPolicy.cleanName(file.getOriginalFilename()));
        saved.setSizeBytes(file.getSize());
        saved.setObjectKey(stored.objectKey());
        fileRepository.save(saved);
        learnerActivity.touch(ctx.learner().getId());
        return overview(ctx.lesson(), submission);
    }

    @Override
    @Transactional
    public AssignmentPayloads.Overview deleteFile(String learnerEmail, UUID lessonId, UUID fileId) {
        Context ctx = open(learnerEmail, lessonId);
        AssignmentSubmission submission = requireEditable(ctx);
        AssignmentDeposit draft = draftOf(submission)
                .orElseThrow(() -> new ResourceNotFoundException("Fichier", "id", fileId));
        // Seuls les fichiers du dépôt en cours se retirent : ce qui a été rendu reste, avec son historique
        AssignmentFile file = fileRepository.findByIdAndDepositIdAndIsDeletedFalse(fileId, draft.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Fichier", "id", fileId));
        file.setDeleted(true);
        file.setDeletedAt(now());
        file.setDeletedBy(learnerEmail);
        fileRepository.save(file);
        storageService.delete(file.getObjectKey());
        return overview(ctx.lesson(), submission);
    }

    @Override
    @Transactional
    public AssignmentPayloads.Overview submit(String learnerEmail, UUID lessonId, AssignmentPayloads.SubmitRequest request) {
        Context ctx = open(learnerEmail, lessonId);
        AssignmentSubmission submission = requireEditable(ctx);
        AssignmentDeposit draft = draftOf(submission).filter(d -> fileRepository.countByDepositIdAndIsDeletedFalse(d.getId()) > 0)
                .orElseThrow(() -> conflict("Ajoutez au moins un fichier avant de rendre votre travail."));
        String note = AssignmentPolicy.cleanNote(request == null ? null : request.getNote());

        LocalDateTime now = now();
        draft.setSubmittedAt(now);
        // Le retard se juge sur le premier rendu : une reprise corrige un travail déjà rendu
        draft.setLate(draft.getNumber() == 1 && AssignmentPolicy.isLate(submission.getDueAt(), now));
        draft.setNote(note);
        depositRepository.save(draft);

        submission.setStatus(AssignmentStatus.SUBMITTED);
        submissionRepository.save(submission);

        markCompleted(ctx, now);
        learnerActivity.touch(ctx.learner().getId());
        certificateService.issueIfEligible(ctx.learner().getId(), ctx.lesson().getModule().getBootcamp().getId());
        log.info("Travail {} rendu par l'apprenant {} (dépôt {}{})", lessonId, ctx.learner().getId(), draft.getNumber(),
                draft.isLate() ? ", en retard" : "");
        return overview(ctx.lesson(), submission);
    }

    // =========================================================================
    //  PRIVÉ
    // =========================================================================

    /** Contrôles communs : apprenant, leçon (un travail publié), accès à la formation et module ouvert. */
    private Context open(String learnerEmail, UUID lessonId) {
        Learner learner = access.requireLearner(learnerEmail);
        CourseLesson lesson = lessonRepository.findByIdAndIsDeletedFalse(lessonId)
                .filter(l -> !l.getModule().isDeleted() && l.getType() == LessonType.ASSIGNMENT && l.getStatus() != LessonStatus.DRAFT)
                .orElseThrow(() -> new ResourceNotFoundException("Travail", "id", lessonId));
        access.requireAccess(learner, lesson.getModule().getBootcamp().getId());
        if (lesson.getStatus() == LessonStatus.SCHEDULED) {
            throw access.forbidden("Ce travail n'est pas encore disponible.");
        }
        if (access.isModuleLocked(learner, lesson)) {
            throw access.forbidden("Terminez d'abord les leçons du module précédent.");
        }
        return new Context(learner, lesson);
    }

    private java.util.Optional<AssignmentSubmission> submissionOf(Context ctx) {
        return submissionRepository.findByLessonIdAndLearnerIdAndIsDeletedFalse(ctx.lesson().getId(), ctx.learner().getId());
    }

    /** Le travail doit être ouvert et pas encore validé. */
    private AssignmentSubmission requireEditable(Context ctx) {
        AssignmentSubmission submission = submissionOf(ctx)
                .orElseThrow(() -> conflict("Ouvrez d'abord le travail avant d'y déposer des fichiers."));
        if (submission.getStatus() == AssignmentStatus.VALIDATED) {
            throw conflict("Ce travail est validé : il n'est plus modifiable.");
        }
        if (!submission.getStatus().learnerCanEdit()) {
            throw conflict("Votre travail est rendu : il est en attente de correction.");
        }
        return submission;
    }

    private java.util.Optional<AssignmentDeposit> draftOf(AssignmentSubmission submission) {
        List<AssignmentDeposit> all = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(submission.getId());
        return all.isEmpty() || !all.get(all.size() - 1).isDraft()
                ? java.util.Optional.empty() : java.util.Optional.of(all.get(all.size() - 1));
    }

    /** Le dépôt en cours, créé au premier fichier (et à la première reprise après une demande de correction). */
    private AssignmentDeposit currentDraft(AssignmentSubmission submission) {
        List<AssignmentDeposit> all = depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(submission.getId());
        if (!all.isEmpty() && all.get(all.size() - 1).isDraft()) return all.get(all.size() - 1);
        AssignmentDeposit created = new AssignmentDeposit();
        created.setSubmission(submission);
        created.setNumber(all.size() + 1);
        return depositRepository.save(created);
    }

    private void markCompleted(Context ctx, LocalDateTime now) {
        LessonProgress progress = progressRepository.findByLearnerIdAndLessonId(ctx.learner().getId(), ctx.lesson().getId())
                .orElseGet(() -> {
                    LessonProgress created = new LessonProgress();
                    created.setLearner(ctx.learner());
                    created.setLesson(ctx.lesson());
                    return created;
                });
        progress.applyCompleted(true, now);
        progressRepository.save(progress);
    }

    private AssignmentPayloads.Overview overview(CourseLesson lesson, AssignmentSubmission submission) {
        LocalDateTime now = now();
        List<AssignmentDeposit> deposits = submission == null ? List.of()
                : depositRepository.findAllBySubmissionIdAndIsDeletedFalseOrderByNumberAsc(submission.getId());
        Map<UUID, List<AssignmentFile>> filesByDeposit = deposits.isEmpty() ? Map.of()
                : fileRepository.findAllByDepositIdInAndIsDeletedFalseOrderByCreatedAtAsc(
                                deposits.stream().map(AssignmentDeposit::getId).toList()).stream()
                        .collect(Collectors.groupingBy(f -> f.getDeposit().getId()));

        List<AssignmentPayloads.Deposit> items = deposits.stream().map(d -> AssignmentPayloads.Deposit.builder()
                .number(d.getNumber())
                .submittedAt(d.getSubmittedAt())
                .late(d.isLate())
                .note(d.getNote())
                .files(filesByDeposit.getOrDefault(d.getId(), List.of()).stream().map(f -> AssignmentPayloads.FileItem.builder()
                        .id(f.getId().toString())
                        .name(f.getName())
                        .sizeLabel(AssignmentPolicy.sizeLabel(f.getSizeBytes()))
                        .uploadedAt(f.getCreatedAt())
                        .downloadUrl(storageService.presignedGetUrl(f.getObjectKey(), AssignmentPolicy.DOWNLOAD_LINK_MINUTES))
                        .build()).toList())
                .feedback(List.of())
                .build()).toList();

        Set<String> extensions = new TreeSet<>(AssignmentPolicy.ACCEPTED_EXTENSIONS);
        return AssignmentPayloads.Overview.builder()
                .lessonId(lesson.getId().toString())
                .title(lesson.getTitle())
                .kind(lesson.getAssignmentKind())
                .required(lesson.isAssignmentRequired())
                .dueAmount(lesson.getAssignmentDueAmount())
                .dueUnit(lesson.getAssignmentDueUnit())
                .status(submission == null ? AssignmentPayloads.NOT_STARTED : submission.getStatus().name())
                .startedAt(submission == null ? null : submission.getStartedAt())
                .dueAt(submission == null ? null : submission.getDueAt())
                .overdue(submission != null && AssignmentPolicy.isOverdue(submission.getStatus(), submission.getDueAt(), now))
                .acceptedExtensions(List.copyOf(extensions))
                .maxFileMb(AssignmentPolicy.MAX_FILE_MB)
                .maxFiles(AssignmentPolicy.MAX_FILES_PER_DEPOSIT)
                .deposits(items)
                .build();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(access.zone());
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
