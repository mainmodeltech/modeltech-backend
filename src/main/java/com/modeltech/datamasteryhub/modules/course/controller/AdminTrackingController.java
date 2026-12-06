package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.modules.course.dto.TrackingPayloads;
import com.modeltech.datamasteryhub.modules.course.service.TrackingDigestExporter;
import com.modeltech.datamasteryhub.modules.course.service.TrackingOverviewService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collection;

/**
 * Suivi des apprenants sur toutes les cohortes : vue d'ensemble et rapport d'une période (JSON, CSV, PDF).
 * Réservé au personnel qui voit le suivi des sessions ({@code SESSIONS_VIEW}) ; la portée (toutes les cohortes ou
 * seulement les siennes) suit {@code SCOPE_ALL_SESSIONS}. Pas d'accès pour les partenaires.
 */
@RestController
@RequestMapping("/api/v1/admin/tracking")
@RequiredArgsConstructor
@Tag(name = "Admin - Suivi des apprenants")
public class AdminTrackingController {

    private final TrackingOverviewService overviewService;
    private final TrackingDigestExporter exporter;

    @GetMapping("/overview")
    public TrackingPayloads.Overview overview(@RequestParam(defaultValue = "false") boolean includeEnded, Authentication authentication) {
        return overviewService.overview(authentication.getName(), authorities(authentication), includeEnded);
    }

    @GetMapping("/digest")
    public TrackingPayloads.Digest digest(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          Authentication authentication) {
        return overviewService.digest(from, to, authentication.getName(), authorities(authentication));
    }

    /** {@code kind} : {@code cohortes} (une ligne par cohorte) ou {@code relances} (une ligne par apprenant à relancer). */
    @GetMapping("/digest.csv")
    public ResponseEntity<byte[]> digestCsv(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                            @RequestParam(defaultValue = "cohortes") String kind,
                                            Authentication authentication) {
        TrackingPayloads.Digest digest = overviewService.digest(from, to, authentication.getName(), authorities(authentication));
        byte[] body = switch (kind) {
            case "cohortes" -> exporter.cohortsCsv(digest);
            case "relances" -> exporter.followUpsCsv(digest);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type d'export inconnu : « cohortes » ou « relances ».");
        };
        return file(body, new MediaType("text", "csv", StandardCharsets.UTF_8), "suivi-" + kind + "-" + digest.getFrom() + ".csv");
    }

    @GetMapping("/digest.pdf")
    public ResponseEntity<byte[]> digestPdf(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                            Authentication authentication) {
        TrackingPayloads.Digest digest = overviewService.digest(from, to, authentication.getName(), authorities(authentication));
        return file(exporter.pdf(digest), MediaType.APPLICATION_PDF, "suivi-apprenants-" + digest.getFrom() + ".pdf");
    }

    private static ResponseEntity<byte[]> file(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    private static Collection<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }
}
