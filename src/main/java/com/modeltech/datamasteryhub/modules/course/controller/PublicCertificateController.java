package com.modeltech.datamasteryhub.modules.course.controller;

import com.modeltech.datamasteryhub.common.dto.ApiResponse;
import com.modeltech.datamasteryhub.common.ratelimit.IpRateLimiter;
import com.modeltech.datamasteryhub.modules.course.dto.CertificatePayloads;
import com.modeltech.datamasteryhub.modules.course.service.CertificatePdfGenerator;
import com.modeltech.datamasteryhub.modules.course.service.CertificateService;
import com.modeltech.datamasteryhub.modules.course.service.CertificateShareCardRenderer;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/** Vérification publique d'un certificat (page ouverte depuis le QR code ou le lien LinkedIn). */
@RestController
@RequestMapping("/api/v1/certificates")
@RequiredArgsConstructor
@Tag(name = "Public - Certificats")
public class PublicCertificateController {

    private static final MediaType HTML_UTF8 = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final CertificateService certificateService;
    private final CertificateShareCardRenderer cardRenderer;
    private final IpRateLimiter rateLimiter;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${app.frontend.certificate-path:/certificats}")
    private String certificatePath;

    @GetMapping("/{publicId}")
    public ResponseEntity<ApiResponse<CertificatePayloads.PublicCertificate>> verify(
            @PathVariable String publicId, HttpServletRequest request) {
        rateLimiter.check(request, IpRateLimiter.VERIFY_SCOPE);
        return ResponseEntity.ok(ApiResponse.ok("Certificat", certificateService.verify(publicId)));
    }

    @GetMapping("/{publicId}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String publicId, HttpServletRequest request) {
        rateLimiter.check(request, IpRateLimiter.VERIFY_SCOPE);
        byte[] pdf = certificateService.pdf(publicId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("Certificat-" + publicId.toUpperCase() + ".pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf);
    }

    /*
     * card.png et share ne passent pas par la limite d'appels par IP : le site les relaie (nginx), donc
     * toutes les requêtes arrivent de l'adresse du serveur du site et se partageraient un seul compteur,
     * ce qui casserait l'aperçu pour tout le monde. Ils restent bornés : un identifiant inconnu coûte une
     * recherche en base, et l'image d'un certificat existant est mise en cache.
     */

    /** Image d'aperçu (1200 × 630) affichée quand le lien est partagé sur LinkedIn, WhatsApp, etc. */
    @GetMapping("/{publicId}/card.png")
    public ResponseEntity<byte[]> card(@PathVariable String publicId) {
        byte[] png = cardRenderer.renderCached(cardOf(certificateService.verify(publicId)));
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .header("X-Content-Type-Options", "nosniff")
                .body(png);
    }

    /**
     * Page lue par les robots de partage (le site les route ici à la place de la page du certificat) :
     * des balises Open Graph, et une redirection vers la vraie page pour un humain qui y arriverait.
     */
    @GetMapping(value = "/{publicId}/share", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> share(@PathVariable String publicId) {
        CertificatePayloads.PublicCertificate c = certificateService.verify(publicId);
        String page = base() + certificatePath + "/" + c.getPublicId();
        String image = page + "/card.png";
        boolean revoked = !"VALID".equals(c.getStatus());
        String kind = CertificatePdfGenerator.Kind.of(c.getKind()).subtitle().toLowerCase(Locale.ROOT);

        String title = revoked
                ? "Certificat révoqué — " + c.getRecipientName()
                : c.getRecipientName() + " — certificat " + kind;
        String description = revoked
                ? "Ce certificat Model Technologie a été révoqué et n'est plus valable."
                : c.getFormationTitle() + ". Certificat authentique délivré par Model Technologie, vérifiable en ligne.";

        String html = """
                <!doctype html>
                <html lang="fr">
                <head>
                <meta charset="utf-8">
                <title>%1$s</title>
                <meta name="robots" content="noindex">
                <meta name="description" content="%2$s">
                <link rel="canonical" href="%3$s">
                <meta property="og:type" content="website">
                <meta property="og:site_name" content="Model Technologie">
                <meta property="og:locale" content="fr_FR">
                <meta property="og:title" content="%1$s">
                <meta property="og:description" content="%2$s">
                <meta property="og:url" content="%3$s">
                <meta property="og:image" content="%4$s">
                <meta property="og:image:type" content="image/png">
                <meta property="og:image:width" content="%5$d">
                <meta property="og:image:height" content="%6$d">
                <meta property="og:image:alt" content="%1$s">
                <meta name="twitter:card" content="summary_large_image">
                <meta name="twitter:title" content="%1$s">
                <meta name="twitter:description" content="%2$s">
                <meta name="twitter:image" content="%4$s">
                <meta http-equiv="refresh" content="0;url=%3$s">
                </head>
                <body>
                <p><a href="%3$s">Voir le certificat</a></p>
                </body>
                </html>
                """.formatted(esc(title), esc(description), esc(page), esc(image),
                CertificateShareCardRenderer.WIDTH, CertificateShareCardRenderer.HEIGHT);

        return ResponseEntity.ok()
                .contentType(HTML_UTF8)
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic())
                .header("X-Robots-Tag", "noindex")
                .header("X-Content-Type-Options", "nosniff")
                .body(html);
    }

    private CertificateShareCardRenderer.Card cardOf(CertificatePayloads.PublicCertificate c) {
        return new CertificateShareCardRenderer.Card(
                c.getRecipientName(),
                CertificatePdfGenerator.Kind.of(c.getKind()).subtitle(),
                c.getFormationTitle(),
                c.getPublicId(),
                !"VALID".equals(c.getStatus()));
    }

    private String base() {
        return frontendUrl.replaceAll("/+$", "");
    }

    private static String esc(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value, "UTF-8");
    }
}
