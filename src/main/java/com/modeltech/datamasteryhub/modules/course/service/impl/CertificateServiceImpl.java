package com.modeltech.datamasteryhub.modules.course.service.impl;

import com.modeltech.datamasteryhub.modules.audit.service.AuditAction;
import com.modeltech.datamasteryhub.modules.audit.service.AuditService;
import com.modeltech.datamasteryhub.modules.audit.service.AuditFlag;
import com.modeltech.datamasteryhub.exception.ResourceNotFoundException;
import com.modeltech.datamasteryhub.modules.auth.entity.Learner;
import com.modeltech.datamasteryhub.modules.auth.permission.Permission;
import com.modeltech.datamasteryhub.modules.auth.repository.LearnerRepository;
import com.modeltech.datamasteryhub.modules.course.dto.CertificatePayloads;
import com.modeltech.datamasteryhub.modules.course.entity.Certificate;
import com.modeltech.datamasteryhub.modules.course.repository.CertificateRepository;
import com.modeltech.datamasteryhub.modules.course.service.CertificateEligibility;
import com.modeltech.datamasteryhub.modules.course.service.CertificateIssuedEvent;
import com.modeltech.datamasteryhub.modules.course.service.CertificatePdfGenerator;
import com.modeltech.datamasteryhub.modules.course.service.CertificateService;
import com.modeltech.datamasteryhub.modules.notification.service.CertificateNotice;
import com.modeltech.datamasteryhub.modules.notification.service.NotificationService;
import com.modeltech.datamasteryhub.modules.training.entity.Bootcamp;
import com.modeltech.datamasteryhub.modules.training.entity.BootcampSession;
import com.modeltech.datamasteryhub.modules.training.entity.Enrollment;
import com.modeltech.datamasteryhub.modules.training.repository.BootcampSessionRepository;
import com.modeltech.datamasteryhub.modules.training.repository.EnrollmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CertificateServiceImpl implements CertificateService {

    private static final String SYSTEM = "système";
    private static final String ID_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // sans 0/O/1/I : lisible à voix haute
    /** Jeu de caractères de la police du PDF (Helvetica, WinAnsi) : un caractère hors de ce jeu ne s'imprimerait pas. */
    private static final java.nio.charset.Charset PRINTABLE = java.nio.charset.Charset.forName("windows-1252");
    private static final Set<String> STOP_WORDS = Set.of("de", "du", "des", "la", "le", "les", "et", "au", "aux",
            "pour", "en", "sur", "un", "une", "ses", "son", "avec", "dans", "par");

    private final SecureRandom random = new SecureRandom();

    private final CertificateRepository certificateRepository;
    private final LearnerRepository learnerRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final BootcampSessionRepository sessionRepository;
    private final CertificateEligibility eligibility;
    private final com.modeltech.datamasteryhub.modules.course.service.SessionAccessPolicy sessionAccess;
    private final CertificatePdfGenerator pdfGenerator;
    private final NotificationService notificationService;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactionManager;
    private final AuditService audit;

    @Value("${app.certificate.signatory-name:Patrick Lionnel DOOKO}")
    private String signatoryName;

    @Value("${app.certificate.signatory-title:Gérant, Model Technologie}")
    private String signatoryTitle;

    @Value("${app.certificate.issuer:Model Technologie}")
    private String issuer;

    @Value("${app.certificate.id-prefix:MT}")
    private String idPrefix;

    @Value("${app.certificate.linkedin-organization-id:103600105}")
    private String linkedInOrganizationId;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${app.frontend.certificate-path:/certificats}")
    private String certificatePath;

    // =========================================================================
    //  DÉLIVRANCE
    // =========================================================================

    @Override
    @Transactional
    public Optional<String> issueIfEligible(UUID learnerId, UUID bootcampId) {
        // Jamais de redélivrance automatique : un certificat révoqué ne revient que par une décision humaine
        if (certificateRepository.existsByLearnerIdAndBootcampIdAndIsDeletedFalse(learnerId, bootcampId)) {
            return Optional.empty();
        }
        Learner learner = learnerRepository.findByIdAndIsDeletedFalse(learnerId).orElse(null);
        if (learner == null) return Optional.empty();
        Enrollment enrollment = enrollmentRepository.findAccessibleByLearner(learnerId).stream()
                .filter(e -> e.getRegistration().getBootcamp().getId().equals(bootcampId)).findFirst().orElse(null);
        if (enrollment == null) return Optional.empty();

        Bootcamp bootcamp = enrollment.getRegistration().getBootcamp();
        CertificateEligibility.Evaluation evaluation = eligibility.evaluate(learner, bootcamp, enrollment.getSession());
        if (!evaluation.eligible()) return Optional.empty();

        // Éligible : certificat « à valider », ni visible de l'apprenant ni envoyé tant qu'une personne habilitée ne l'a pas validé
        return Optional.of(issue(learner, bootcamp, enrollment.getSession(), evaluation.includesProject(), SYSTEM, false, null, true).getPublicId());
    }

    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate issueManually(UUID sessionId, UUID learnerId, CertificatePayloads.IssueRequest request,
                                                              String actorEmail, Collection<String> actorRoles) {
        BootcampSession session = sessionRepository.findByIdAndIsDeletedFalse(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session", "id", sessionId));
        sessionAccess.require(session, actorEmail, actorRoles);
        Enrollment enrollment = enrollmentRepository.findActiveBySession(sessionId).stream()
                .filter(e -> e.getLearner().getId().equals(learnerId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Apprenant", "id", learnerId));
        Bootcamp bootcamp = session.getBootcamp();

        if (certificateRepository.findByLearnerIdAndBootcampIdAndStatusAndIsDeletedFalse(learnerId, bootcamp.getId(), Certificate.VALID).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cet apprenant a déjà un certificat valide pour cette formation.");
        }
        // Un certificat « à valider » existe déjà (délivrance automatique) : la délivrance manuelle le valide
        Optional<Certificate> waiting = certificateRepository.findByLearnerIdAndBootcampIdAndStatusAndIsDeletedFalse(learnerId, bootcamp.getId(), Certificate.PENDING);
        if (waiting.isPresent()) return validate(waiting.get().getPublicId(), actorEmail);

        CertificateEligibility.Evaluation evaluation = eligibility.evaluate(enrollment.getLearner(), bootcamp, session);
        boolean force = Boolean.TRUE.equals(request.getForce());
        String reason = request.getReason() == null ? null : request.getReason().trim();
        if (!evaluation.eligible()) {
            if (!force) {
                String missing = evaluation.conditions().stream().filter(c -> !c.isMet())
                        .map(c -> c.getLabel() + " (" + c.getValueLabel() + ")").collect(Collectors.joining(", "));
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Conditions non remplies : " + (missing.isEmpty() ? "programme vide" : missing)
                                + ". Utilisez force avec un motif pour déroger.");
            }
            if (!actorRoles.contains(Permission.CERTIFICATES_OVERRIDE.name())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n'avez pas le droit de délivrer un certificat par dérogation.");
            }
            if (reason == null || reason.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le motif de la dérogation est obligatoire.");
            }
        }
        boolean forced = force && !evaluation.eligible();
        Certificate certificate = issue(enrollment.getLearner(), bootcamp, session, evaluation.includesProject(),
                actorEmail, forced, forced ? reason : null, false);
        return toAdmin(certificate);
    }

    /**
     * Délivre un certificat sans passer par un compte apprenant : la personne et la formation sont saisies, rien n'est vérifié.
     * Valide tout de suite (le lien de vérification se partage aussitôt) ; aucun e-mail, faute de compte.
     */
    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate issueManual(CertificatePayloads.ManualIssueRequest request, String actorEmail) {
        String name = printable(request.getRecipientName(), "Le nom");
        String title = printable(request.getFormationTitle(), "La formation");
        String duration = optionalPrintable(request.getDurationLabel(), "La durée");
        String trainer = optionalPrintable(request.getTrainerName(), "Le nom du formateur");
        List<String> skills = request.getSkills() == null ? List.of()
                : request.getSkills().stream().filter(s -> s != null && !s.isBlank()).map(s -> printable(s, "Une compétence")).toList();

        LocalDate start = request.getPeriodStart();
        LocalDate end = request.getPeriodEnd();
        checkPeriod(start, end);

        // Garde-fou contre le double envoi : le même nom, la même formation et la même période ne se délivrent qu'une fois
        certificateRepository.findAllByManualEntryTrueAndRecipientNameIgnoreCaseAndFormationTitleIgnoreCaseAndStatusAndIsDeletedFalse(
                        name, title, Certificate.VALID).stream()
                .filter(existing -> Objects.equals(existing.getPeriodStart(), start) && Objects.equals(existing.getPeriodEnd(), end))
                .findFirst().ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Un certificat identique existe déjà (" + existing.getPublicId()
                            + "). Révoquez-le d'abord si vous voulez le délivrer de nouveau.");
                });

        String email = normalizeEmail(request.getEmail());
        if (Boolean.TRUE.equals(request.getSendEmail()) && email == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez une adresse e-mail pour envoyer le certificat.");
        }
        boolean sendNow = email != null && !Boolean.FALSE.equals(request.getSendEmail());

        LocalDateTime issuedAt = request.getIssuedOn() == null ? LocalDateTime.now() : request.getIssuedOn().atTime(12, 0);
        Certificate c = new Certificate();
        c.setPublicId(nextPublicId(codeFromTitle(title), issuedAt));
        c.setManualEntry(true);
        c.setRecipientEmail(email);
        c.setRecipientName(name);
        c.setFormationTitle(title);
        c.setDurationLabel(duration);
        c.setPeriodStart(start);
        c.setPeriodEnd(end);
        c.setSkills(skills.stream().limit(6).toList());
        c.setIncludesProject(Boolean.TRUE.equals(request.getIncludesProject()));
        c.setKind(CertificatePdfGenerator.Kind.of(request.getKind()).name());
        c.setDescription(optionalPrintable(request.getDescription(), "Le texte libre"));
        c.setHonors(Boolean.TRUE.equals(request.getHonors()));
        c.setSignatoryName(signatoryName);
        c.setSignatoryTitle(signatoryTitle);
        c.setTrainerName(trainer);
        c.setIssuedAt(issuedAt);
        c.setEligibleAt(issuedAt);
        c.setIssuedBy(actorEmail);
        c.setStatus(Certificate.VALID);
        Certificate saved = certificateRepository.save(c);

        log.info("Certificat {} délivré par saisie manuelle à {} pour « {} » ({})", saved.getPublicId(), name, title, actorEmail);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("saisie", "manuelle, sans compte apprenant");
        if (start != null) details.put("période", start + " → " + end);
        if (email != null) details.put("e-mail", email + (sendNow ? " (envoi immédiat)" : " (sans envoi)"));
        audit.record(AuditAction.CERTIFICATE_ISSUED, "Certificate", saved.getPublicId(),
                "Certificat " + saved.getPublicId() + " délivré par saisie manuelle à " + name + " pour « " + title + " »",
                details, AuditFlag.OVERRIDE);
        if (sendNow) events.publishEvent(new CertificateIssuedEvent(saved.getPublicId()));   // e-mail envoyé après validation de la transaction
        return toAdmin(saved);
    }

    /** Photographie les informations du certificat, lui attribue son numéro et programme l'e-mail après validation de la transaction. */
    private Certificate issue(Learner learner, Bootcamp bootcamp, BootcampSession session, boolean includesProject,
                              String issuedBy, boolean forced, String forceReason, boolean pending) {
        LocalDateTime now = LocalDateTime.now();
        Certificate c = new Certificate();
        c.setPublicId(nextPublicId(formationCode(bootcamp), now));
        c.setLearner(learner);
        c.setBootcamp(bootcamp);
        c.setSession(session);
        c.setRecipientName(learner.getFullName());
        c.setFormationTitle(bootcamp.getTitle());
        c.setDurationLabel(bootcamp.getDuration());
        c.setSkills(bootcamp.getBenefits() == null ? List.of()
                : bootcamp.getBenefits().stream().filter(b -> b != null && !b.isBlank()).map(String::trim).limit(6).toList());
        c.setIncludesProject(includesProject);
        c.setSignatoryName(signatoryName);
        c.setSignatoryTitle(signatoryTitle);
        c.setTrainerName(session != null && session.getTrainer() != null ? session.getTrainer().getFullName() : null);
        c.setIssuedAt(now);
        c.setIssuedBy(issuedBy);
        c.setForced(forced);
        c.setForceReason(forceReason);
        c.setEligibleAt(now);
        c.setStatus(pending ? Certificate.PENDING : Certificate.VALID);
        Certificate saved = certificateRepository.save(c);
        log.info("Certificat {} {} pour {} « {} » ({}{})", saved.getPublicId(), pending ? "à valider" : "délivré", learner.getEmail(), bootcamp.getTitle(),
                issuedBy, forced ? ", dérogation" : "");
        if (!pending) {
            events.publishEvent(new CertificateIssuedEvent(saved.getPublicId()));
            audit.record(AuditAction.CERTIFICATE_ISSUED, "Certificate", saved.getPublicId(),
                    "Certificat " + saved.getPublicId() + " délivré à " + learner.getFullName() + " pour « " + bootcamp.getTitle() + " »"
                            + (forced ? " par dérogation : " + forceReason : ""),
                    forced ? java.util.Map.of("motif", String.valueOf(forceReason)) : null, forced ? AuditFlag.OVERRIDE : null);
        }
        return saved;
    }

    // =========================================================================
    //  RÉVOCATION, RENVOI, LISTES
    // =========================================================================

    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate revoke(String publicId, String reason, String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (!c.isValid() && !c.isPending()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat est déjà révoqué.");
        c.setStatus(Certificate.REVOKED);
        c.setRevokedAt(LocalDateTime.now());
        c.setRevokedReason(reason.trim());
        audit.record(AuditAction.CERTIFICATE_REVOKED, "Certificate", publicId,
                "Certificat " + publicId + " de " + c.getRecipientName() + " révoqué : " + reason.trim());
        log.info("Certificat {} révoqué par {} : {}", publicId, actorEmail, reason);
        return toAdmin(certificateRepository.save(c));
    }

    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate validate(String publicId, String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (!c.isPending()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat n'est pas en attente de validation.");
        c.setStatus(Certificate.VALID);
        c.setIssuedAt(LocalDateTime.now());
        c.setIssuedBy(actorEmail);
        Certificate saved = certificateRepository.save(c);
        audit.record(AuditAction.CERTIFICATE_VALIDATED, "Certificate", publicId,
                "Certificat " + publicId + " de " + c.getRecipientName() + " validé : visible de l'apprenant et envoyé par e-mail");
        log.info("Certificat {} validé par {} : visible et envoyé à {}", publicId, actorEmail, c.getLearner().getEmail());
        events.publishEvent(new CertificateIssuedEvent(saved.getPublicId()));   // e-mail envoyé après validation de la transaction
        return toAdmin(saved);
    }

    @Override
    @Transactional
    public CertificatePayloads.ValidateBatchResult validateAll(List<String> publicIds, String actorEmail) {
        int validated = 0;
        List<String> failed = new java.util.ArrayList<>();
        for (String id : publicIds) {
            try {
                // Appel interne (sans proxy) : un refus (introuvable, déjà validé) est levé avant toute écriture et n'annule pas les autres
                validate(id, actorEmail);
                validated++;
            } catch (RuntimeException e) {
                log.warn("Validation du certificat {} impossible : {}", id, e.getMessage());
                failed.add(id);
            }
        }
        return CertificatePayloads.ValidateBatchResult.builder().validated(validated).failed(failed).build();
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] preview(String publicId) {
        Certificate c = requireByPublicId(publicId);
        if (c.getStatus().equals(Certificate.REVOKED)) throw new ResponseStatusException(HttpStatus.GONE, "Ce certificat a été révoqué.");
        return pdfGenerator.generate(document(c), true);
    }

    @Override
    @Transactional
    public void resend(String publicId, String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (!c.isValid()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat est révoqué.");
        String to = recipientAddress(c);
        if (to == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce certificat n'a pas d'adresse e-mail : ajoutez-en une, puis envoyez-le. Vous pouvez aussi partager son lien de vérification.");
        }
        deliver(c, to, false);
        certificateRepository.markEmailed(publicId, LocalDateTime.now());   // transaction d'écriture de cette méthode
        audit.record(AuditAction.CERTIFICATE_EMAILED, "Certificate", publicId,
                "Certificat " + publicId + " de " + c.getRecipientName() + " envoyé par e-mail à " + to + " par " + actorEmail);
        log.info("Certificat {} envoyé à {} par {}", publicId, to, actorEmail);
    }

    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate update(String publicId, CertificatePayloads.UpdateRequest request, String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (Certificate.REVOKED.equals(c.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat est révoqué : il ne peut plus être modifié.");
        }
        String name = printable(request.getRecipientName(), "Le nom");
        String title = printable(request.getFormationTitle(), "La formation");
        String duration = optionalPrintable(request.getDurationLabel(), "La durée");
        String trainer = optionalPrintable(request.getTrainerName(), "Le nom du formateur");
        String description = optionalPrintable(request.getDescription(), "Le texte libre");
        List<String> skills = request.getSkills() == null ? List.of()
                : request.getSkills().stream().filter(sk -> sk != null && !sk.isBlank()).map(sk -> printable(sk, "Une compétence")).limit(6).toList();
        LocalDate start = request.getPeriodStart();
        LocalDate end = request.getPeriodEnd();
        checkPeriod(start, end);
        String kind = request.getKind() == null ? c.getKind() : CertificatePdfGenerator.Kind.of(request.getKind()).name();
        boolean honors = request.getHonors() == null ? c.isHonors() : request.getHonors();
        boolean project = request.getIncludesProject() == null ? c.isIncludesProject() : request.getIncludesProject();

        String email = recipientAddress(c);
        if (Boolean.TRUE.equals(request.getResend()) && email == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ce certificat n'a pas d'adresse e-mail : ajoutez-en une avant de le renvoyer.");
        }

        // Même garde-fou que la saisie : la correction ne doit pas créer un doublon d'un autre certificat valide
        if (c.isManualEntry()) {
            certificateRepository.findAllByManualEntryTrueAndRecipientNameIgnoreCaseAndFormationTitleIgnoreCaseAndStatusAndIsDeletedFalse(
                            name, title, Certificate.VALID).stream()
                    .filter(other -> !other.getId().equals(c.getId()))
                    .filter(other -> Objects.equals(other.getPeriodStart(), start) && Objects.equals(other.getPeriodEnd(), end))
                    .findFirst().ifPresent(other -> {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Un autre certificat identique existe déjà (" + other.getPublicId()
                                + "). Révoquez-le d'abord si vous voulez les fusionner.");
                    });
        }

        // La date ne change que si elle est modifiée : sinon l'heure d'origine est conservée
        LocalDateTime issuedAt = request.getIssuedOn() == null || request.getIssuedOn().equals(c.getIssuedAt().toLocalDate())
                ? c.getIssuedAt() : request.getIssuedOn().atTime(12, 0);

        Map<String, Object> changes = new LinkedHashMap<>();
        trackChange(changes, "nom", c.getRecipientName(), name);
        trackChange(changes, "formation", c.getFormationTitle(), title);
        trackChange(changes, "durée", c.getDurationLabel(), duration);
        trackChange(changes, "période", c.getPeriodStart() == null ? null : c.getPeriodStart() + " → " + c.getPeriodEnd(),
                start == null ? null : start + " → " + end);
        trackChange(changes, "compétences", c.getSkills() == null ? "" : String.join(" ; ", c.getSkills()), String.join(" ; ", skills));
        trackChange(changes, "type", c.getKind(), kind);
        trackChange(changes, "texte libre", c.getDescription(), description);
        trackChange(changes, "honneurs", c.isHonors(), honors);
        trackChange(changes, "projet final", c.isIncludesProject(), project);
        trackChange(changes, "formateur", c.getTrainerName(), trainer);
        trackChange(changes, "date de délivrance", c.getIssuedAt().toLocalDate(), issuedAt.toLocalDate());
        boolean resend = Boolean.TRUE.equals(request.getResend());
        if (changes.isEmpty() && !resend) {
            return toAdmin(c);   // rien à corriger : ni écriture, ni trace dans le journal
        }

        c.setRecipientName(name);
        c.setFormationTitle(title);
        c.setDurationLabel(duration);
        c.setPeriodStart(start);
        c.setPeriodEnd(end);
        c.setSkills(skills);
        c.setKind(kind);
        c.setDescription(description);
        c.setHonors(honors);
        c.setIncludesProject(project);
        c.setTrainerName(trainer);
        c.setIssuedAt(issuedAt);
        Certificate saved = certificateRepository.save(c);

        log.info("Certificat {} corrigé par {} : {}", publicId, actorEmail, changes.keySet());
        Map<String, Object> details = new LinkedHashMap<>(changes);
        if (resend) details.put("e-mail", "certificat corrigé renvoyé à " + email);
        audit.record(AuditAction.CERTIFICATE_UPDATED, "Certificate", publicId,
                "Certificat " + publicId + " corrigé par " + actorEmail + (changes.isEmpty() ? " (renvoi seul)" : " : " + String.join(", ", changes.keySet())),
                details, null);
        if (resend) events.publishEvent(new CertificateIssuedEvent(publicId));   // e-mail envoyé après validation de la transaction
        return toAdmin(saved);
    }

    @Override
    @Transactional
    public CertificatePayloads.AdminCertificate setRecipientEmail(String publicId, CertificatePayloads.RecipientEmailRequest request,
                                                                  String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (!c.isManualEntry()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce certificat est lié à un compte apprenant : son adresse est celle du compte.");
        }
        if (!c.isValid()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat est révoqué.");
        String email = normalizeEmail(request.getEmail());
        if (email == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'adresse e-mail est obligatoire.");
        String previous = c.getRecipientEmail();
        c.setRecipientEmail(email);
        Certificate saved = certificateRepository.save(c);
        audit.record(AuditAction.CERTIFICATE_EMAIL_SET, "Certificate", publicId,
                "Adresse e-mail du certificat " + publicId + " (" + c.getRecipientName() + ") "
                        + (previous == null ? "ajoutée : " : "changée : " + previous + " → ") + email + " par " + actorEmail);
        if (Boolean.TRUE.equals(request.getSend())) events.publishEvent(new CertificateIssuedEvent(publicId));
        return toAdmin(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public void sendPreviewEmail(String publicId, String actorEmail) {
        Certificate c = requireByPublicId(publicId);
        if (!c.isValid()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce certificat est révoqué.");
        if (actorEmail == null || !actorEmail.contains("@")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Votre compte n'a pas d'adresse e-mail à laquelle envoyer l'aperçu.");
        }
        deliver(c, actorEmail, true);
    }

    @Override
    public Page<CertificatePayloads.AdminCertificate> findAllForAdmin(String status, Pageable pageable) {
        String normalized = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        return certificateRepository.search(normalized, pageable).map(this::toAdmin);
    }

    // =========================================================================
    //  PUBLIC ET APPRENANT
    // =========================================================================

    @Override
    public CertificatePayloads.PublicCertificate verify(String publicId) {
        Certificate c = requireByPublicId(publicId);
        if (c.isPending()) throw new ResourceNotFoundException("Certificat introuvable.");   // pas encore validé : n'existe pas pour le public
        return CertificatePayloads.PublicCertificate.builder()
                .publicId(c.getPublicId())
                .status(c.getStatus())
                .recipientName(c.getRecipientName())
                .formationTitle(c.getFormationTitle())
                .durationLabel(c.getDurationLabel())
                .periodStart(c.getPeriodStart())
                .periodEnd(c.getPeriodEnd())
                .skills(c.getSkills())
                .includesProject(c.isIncludesProject())
                .kind(c.getKind())
                .description(c.getDescription())
                .honors(c.isHonors())
                .issuedAt(c.getIssuedAt())
                .issuer(issuer)
                .signatoryName(c.getSignatoryName())
                .signatoryTitle(c.getSignatoryTitle())
                .revokedAt(c.getRevokedAt())
                .build();
    }

    @Override
    public byte[] pdf(String publicId) {
        Certificate c = requireByPublicId(publicId);
        if (c.isPending()) throw new ResourceNotFoundException("Certificat introuvable.");
        if (!c.isValid()) throw new ResponseStatusException(HttpStatus.GONE, "Ce certificat a été révoqué.");
        return render(c);
    }

    @Override
    public List<CertificatePayloads.LearnerCertificate> findForLearner(String learnerEmail) {
        Learner learner = learnerRepository.findByEmailIgnoreCaseAndIsDeletedFalse(learnerEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Espace réservé aux apprenants."));
        return certificateRepository.findAllByLearnerIdAndIsDeletedFalseOrderByIssuedAtDesc(learner.getId()).stream()
                .filter(c -> !c.isPending())   // « à valider » : invisible tant que l'équipe n'a pas validé
                .map(c -> CertificatePayloads.LearnerCertificate.builder()
                        .publicId(c.getPublicId())
                        .formationId(c.getBootcamp().getId().toString())
                        .formationTitle(c.getFormationTitle())
                        .issuedAt(c.getIssuedAt())
                        .status(c.getStatus())
                        .verifyUrl(verifyUrl(c.getPublicId()))
                        .pdfPath("/api/v1/certificates/" + c.getPublicId() + "/pdf")
                        .linkedInUrl(linkedInUrl(c))
                        .build())
                .toList();
    }

    // =========================================================================
    //  E-MAIL ET BALAYAGE
    // =========================================================================

    @Override
    @Transactional(readOnly = true)   // lecture seule : participe à la transaction déjà validée quand il est appelé après commit
    public void notifyIssued(String publicId) {
        Certificate c = requireByPublicId(publicId);
        String to = recipientAddress(c);
        if (to == null) return;   // saisi à la main sans adresse : personne à prévenir
        deliver(c, to, false);
        markEmailedAfterCommit(c.getPublicId());
    }

    /** Adresse d'envoi : celle du compte apprenant, sinon celle saisie pour un certificat manuel (peut être absente). */
    private String recipientAddress(Certificate c) {
        String email = c.getLearner() != null ? c.getLearner().getEmail() : c.getRecipientEmail();
        return email == null || email.isBlank() ? null : email;
    }

    /** Compose l'e-mail (PDF en pièce jointe) et le confie à l'envoi asynchrone. L'appelant note l'envoi (sauf aperçu). */
    private void deliver(Certificate c, String to, boolean preview) {
        Learner learner = c.getLearner();
        notificationService.sendCertificateReadyEmail(new CertificateNotice(
                to, learner != null ? learner.getFirstName() : c.getRecipientName(), c.getFormationTitle(), c.getPublicId(),
                verifyUrl(c.getPublicId()), linkedInUrl(c), render(c), learner == null, c.getKind(), c.isHonors(), preview));
    }

    /**
     * Note l'envoi dans sa propre transaction : appelé par l'écouteur « après validation », la transaction d'origine est déjà terminée
     * (et celle de {@link #notifyIssued} est en lecture seule) : une écriture qui la rejoindrait serait perdue.
     */
    private void markEmailedAfterCommit(String publicId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(status -> certificateRepository.markEmailed(publicId, LocalDateTime.now()));
    }

    /** Adresse nettoyée et en minuscules, ou null si elle est vide. */
    private static String normalizeEmail(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int sweep() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        // Le balayage repart des paires (apprenant, formation), chacune dans sa propre transaction
        List<UUID[]> pairs = tx.execute(status -> enrollmentRepository.findAllForCertificateSweep().stream()
                .map(e -> new UUID[]{e.getLearner().getId(), e.getRegistration().getBootcamp().getId()}).toList());
        int issued = 0;
        for (UUID[] pair : Objects.requireNonNullElse(pairs, List.<UUID[]>of())) {
            try {
                Optional<String> result = tx.execute(status -> issueIfEligible(pair[0], pair[1]));
                if (result != null && result.isPresent()) issued++;
            } catch (RuntimeException e) {
                log.warn("Balayage des certificats : échec pour l'apprenant {} / formation {} : {}", pair[0], pair[1], e.getMessage());
            }
        }
        if (issued > 0) log.info("Balayage des certificats : {} certificat(s) délivré(s)", issued);
        return issued;
    }

    // =========================================================================
    //  PRIVÉ
    // =========================================================================

    private Certificate requireByPublicId(String publicId) {
        String normalized = publicId == null ? "" : publicId.trim().toUpperCase(Locale.ROOT);
        return certificateRepository.findByPublicIdAndIsDeletedFalse(normalized)
                .orElseThrow(() -> new ResourceNotFoundException("Certificat introuvable."));
    }

    private byte[] render(Certificate c) {
        return pdfGenerator.generate(document(c));
    }

    private CertificatePdfGenerator.CertificateDocument document(Certificate c) {
        return new CertificatePdfGenerator.CertificateDocument(
                c.getPublicId(), c.getRecipientName(), c.getFormationTitle(), c.getDurationLabel(),
                c.getSkills(), c.isIncludesProject(), c.getSignatoryName(), c.getSignatoryTitle(),
                c.getTrainerName(), c.getIssuedAt(), verifyUrl(c.getPublicId()), c.getPeriodStart(), c.getPeriodEnd(),
                CertificatePdfGenerator.Kind.of(c.getKind()), c.getDescription(), c.isHonors());
    }

    private String verifyUrl(String publicId) {
        return frontendUrl.replaceAll("/+$", "") + certificatePath + "/" + publicId;
    }

    /** Lien « Ajouter à mon profil LinkedIn » (certification avec numéro et lien de vérification). */
    private String linkedInUrl(Certificate c) {
        return "https://www.linkedin.com/profile/add?startTask=CERTIFICATION_NAME"
                + "&name=" + enc(c.getFormationTitle())
                + "&organizationId=" + enc(linkedInOrganizationId)
                + "&issueYear=" + c.getIssuedAt().getYear()
                + "&issueMonth=" + c.getIssuedAt().getMonthValue()
                + "&certUrl=" + enc(verifyUrl(c.getPublicId()))
                + "&certId=" + enc(c.getPublicId());
    }

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** {@code MT-2026-VBA-00042-K7QX} : suite continue, code de la formation, suffixe aléatoire (empêche d'énumérer les certificats). */
    private String nextPublicId(String formationCode, LocalDateTime now) {
        Long number = jdbc.queryForObject("SELECT nextval('certificate_number_seq')", Long.class);
        StringBuilder suffix = new StringBuilder();
        for (int i = 0; i < 4; i++) suffix.append(ID_ALPHABET.charAt(random.nextInt(ID_ALPHABET.length())));
        return "%s-%d-%s-%05d-%s".formatted(idPrefix, now.getYear(), formationCode, number, suffix);
    }

    /** Code saisi sur la formation, sinon un mot en majuscules du titre (VBA, SQL…), sinon les initiales des premiers mots. */
    String formationCode(Bootcamp bootcamp) {
        if (bootcamp.getCertificateCode() != null && !bootcamp.getCertificateCode().isBlank()) {
            return bootcamp.getCertificateCode();
        }
        return codeFromTitle(bootcamp.getTitle());
    }

    /** Code déduit d'un intitulé : un mot en majuscules (VBA, SQL…), sinon les initiales des premiers mots. */
    String codeFromTitle(String title) {
        String ascii = Normalizer.normalize(title == null ? "" : title, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        List<String> words = Arrays.stream(ascii.split("[^A-Za-z0-9]+")).filter(w -> w.length() >= 2).toList();
        Optional<String> acronym = words.stream().filter(w -> w.length() >= 3 && w.length() <= 6 && w.equals(w.toUpperCase(Locale.ROOT))
                && w.chars().allMatch(Character::isLetter)).findFirst();
        if (acronym.isPresent()) return acronym.get();
        String initials = words.stream().filter(w -> !STOP_WORDS.contains(w.toLowerCase(Locale.ROOT)))
                .limit(3).map(w -> w.substring(0, 1).toUpperCase(Locale.ROOT)).collect(Collectors.joining());
        return initials.length() >= 2 ? initials : "FOR";
    }

    private static void checkPeriod(LocalDate start, LocalDate end) {
        if ((start == null) != (end == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indiquez le début et la fin de la période, ou aucune des deux.");
        }
        if (start != null && end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fin de la période ne peut pas précéder son début.");
        }
    }

    /** Ajoute au journal « avant → après » quand la valeur change. */
    private static void trackChange(Map<String, Object> changes, String label, Object before, Object after) {
        if (!Objects.equals(before, after)) changes.put(label, (before == null ? "(vide)" : before) + " → " + (after == null ? "(vide)" : after));
    }

    /** Texte imprimé dans le PDF : nettoyé des espaces en trop et limité aux caractères que la police du certificat sait dessiner. */
    private static String printable(String value, String label) {
        String text = value == null ? "" : value.trim().replaceAll("\\s+", " ");
        if (text.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " est obligatoire.");
        if (!PRINTABLE.newEncoder().canEncode(text) || text.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + " contient un caractère que le certificat ne sait pas imprimer. Utilisez des lettres latines (accents acceptés).");
        }
        return text;
    }

    private static String optionalPrintable(String value, String label) {
        return value == null || value.isBlank() ? null : printable(value, label);
    }

    private CertificatePayloads.AdminCertificate toAdmin(Certificate c) {
        return CertificatePayloads.AdminCertificate.builder()
                .id(c.getId())
                .publicId(c.getPublicId())
                .learnerId(c.getLearner() != null ? c.getLearner().getId() : null)
                .learnerName(c.getRecipientName())
                .learnerEmail(c.getLearner() != null ? c.getLearner().getEmail() : null)
                .formationId(c.getBootcamp() != null ? c.getBootcamp().getId() : null)
                .manual(c.isManualEntry())
                .recipientEmail(recipientAddress(c))
                .lastEmailedAt(c.getLastEmailedAt())
                .kind(c.getKind())
                .periodStart(c.getPeriodStart())
                .periodEnd(c.getPeriodEnd())
                .durationLabel(c.getDurationLabel())
                .skills(c.getSkills() == null ? List.of() : c.getSkills())
                .includesProject(c.isIncludesProject())
                .honors(c.isHonors())
                .description(c.getDescription())
                .trainerName(c.getTrainerName())
                .linkedInUrl(c.isValid() ? linkedInUrl(c) : null)
                .formationTitle(c.getFormationTitle())
                .sessionId(c.getSession() != null ? c.getSession().getId() : null)
                .sessionName(c.getSession() != null ? c.getSession().getSessionName() : null)
                .issuedAt(c.getIssuedAt())
                .eligibleAt(c.getEligibleAt())
                .issuedBy(c.getIssuedBy())
                .forced(c.isForced())
                .forceReason(c.getForceReason())
                .status(c.getStatus())
                .revokedAt(c.getRevokedAt())
                .revokedReason(c.getRevokedReason())
                .verifyUrl(verifyUrl(c.getPublicId()))
                .build();
    }
}
