package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.common.dto.ApiResponse;
import com.modeltech.datamasteryhub.modules.course.dto.CertificatePayloads;
import com.modeltech.datamasteryhub.modules.course.service.CertificateService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Certificats côté back-office : liste, délivrance depuis le suivi de session, révocation, renvoi. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin - Certificats")
public class AdminCertificateController {

    private final CertificateService certificateService;

    @GetMapping("/certificates")
    public ResponseEntity<ApiResponse<List<CertificatePayloads.AdminCertificate>>> getAll(
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20, sort = "issuedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<CertificatePayloads.AdminCertificate> page = certificateService.findAllForAdmin(status, pageable);
        return ResponseEntity.ok(ApiResponse.page(page.getTotalElements() + " certificat(s)", page));
    }

    /** Bouton « Délivrer le certificat » de la page de suivi de session. */
    @PostMapping("/sessions/{sessionId}/learners/{learnerId}/certificate")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> issue(
            @PathVariable UUID sessionId, @PathVariable UUID learnerId,
            @RequestBody(required = false) CertificatePayloads.IssueRequest request,
            Authentication authentication) {
        CertificatePayloads.IssueRequest body = request != null ? request : new CertificatePayloads.IssueRequest();
        List<String> roles = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Certificat délivré",
                certificateService.issueManually(sessionId, learnerId, body, authentication.getName(), roles)));
    }

    /**
     * « Délivrer un certificat » depuis la page Certificats : pour une personne absente de la base, ou dont la formation n'est pas
     * enregistrée comme terminée. Réservé au droit de dérogation (voir {@code AdminAccessRules}).
     */
    @PostMapping("/certificates/manual")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> issueManual(
            @Valid @RequestBody CertificatePayloads.ManualIssueRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Certificat délivré",
                certificateService.issueManual(request, authentication.getName())));
    }

    @PostMapping("/certificates/{publicId}/revoke")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> revoke(
            @PathVariable String publicId, @Valid @RequestBody CertificatePayloads.RevokeRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok("Certificat révoqué",
                certificateService.revoke(publicId, request.getReason(), authentication.getName())));
    }

    /** Valide un certificat « à valider » : il devient visible pour l'apprenant et lui est envoyé. */
    @PostMapping("/certificates/{publicId}/validate")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> validate(
            @PathVariable String publicId, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok("Certificat validé et envoyé",
                certificateService.validate(publicId, authentication.getName())));
    }

    @PostMapping("/certificates/validate")
    public ResponseEntity<ApiResponse<CertificatePayloads.ValidateBatchResult>> validateAll(
            @Valid @RequestBody CertificatePayloads.ValidateBatchRequest request, Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok("Validation effectuée",
                certificateService.validateAll(request.getPublicIds(), authentication.getName())));
    }

    /** Aperçu PDF (filigrane) d'un certificat à valider, pour le relire avant l'envoi. */
    @GetMapping(value = "/certificates/{publicId}/preview", produces = org.springframework.http.MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> preview(@PathVariable String publicId) {
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"apercu-" + publicId + ".pdf\"")
                .header(org.springframework.http.HttpHeaders.CACHE_CONTROL, "no-store")
                .body(certificateService.preview(publicId));
    }

    @PostMapping("/certificates/{publicId}/resend")
    public ResponseEntity<ApiResponse<Void>> resend(@PathVariable String publicId, Authentication authentication) {
        certificateService.resend(publicId, authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok("E-mail envoyé", null));
    }

    /** Corrige les informations imprimées d'un certificat déjà délivré (droit de dérogation) ; le lien de vérification ne change pas. */
    @PutMapping("/certificates/{publicId}")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> update(
            @PathVariable String publicId, @Valid @RequestBody CertificatePayloads.UpdateRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok("Certificat corrigé",
                certificateService.update(publicId, request, authentication.getName())));
    }

    /** Ajoute ou corrige l'adresse d'un certificat saisi à la main (réservé au droit de dérogation, comme la saisie). */
    @PutMapping("/certificates/{publicId}/email")
    public ResponseEntity<ApiResponse<CertificatePayloads.AdminCertificate>> setEmail(
            @PathVariable String publicId, @Valid @RequestBody CertificatePayloads.RecipientEmailRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.ok("Adresse enregistrée",
                certificateService.setRecipientEmail(publicId, request, authentication.getName())));
    }

    /** S'envoie à soi-même l'e-mail du certificat, pour le relire avant de l'envoyer au destinataire. */
    @PostMapping("/certificates/{publicId}/preview-email")
    public ResponseEntity<ApiResponse<Void>> previewEmail(@PathVariable String publicId, Authentication authentication) {
        certificateService.sendPreviewEmail(publicId, authentication.getName());
        return ResponseEntity.ok(ApiResponse.ok("Aperçu envoyé à " + authentication.getName(), null));
    }
}
