package com.modeltech.datamasteryhub.modules.course.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfGState;
import com.lowagie.text.pdf.PdfShading;
import com.lowagie.text.pdf.PdfShadingPattern;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dessine le certificat (A4 paysage) : composition centrée, vagues aux couleurs de la marque, sceau, signature
 * manuscrite, QR de vérification. Tout est dessiné en vectoriel (fichier léger, net à l'impression) et les polices
 * du site (Bricolage Grotesque, DM Sans) sont embarquées dans le PDF.
 *
 * <p>Le PDF est regénéré à chaque téléchargement à partir des données figées à la délivrance : un changement de
 * mise en page s'applique donc aussi aux certificats déjà délivrés.
 */
@Component
public class CertificatePdfGenerator {

    /** Nature du document : fixe le titre et la phrase (réussite, simple participation, coaching). */
    public enum Kind {
        REUSSITE("DE RÉUSSITE"), PARTICIPATION("DE PARTICIPATION"), COACHING("DE COACHING");

        private final String subtitle;

        Kind(String subtitle) { this.subtitle = subtitle; }

        public String subtitle() { return subtitle; }

        /** Tolérant : une valeur absente ou inconnue (certificats antérieurs) donne « réussite ». */
        public static Kind of(String value) {
            if (value == null) return REUSSITE;
            try { return valueOf(value.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return REUSSITE; }
        }
    }

    /** Ce qui est imprimé : une photographie figée à la délivrance. */
    public record CertificateDocument(
            String publicId,
            String recipientName,
            String formationTitle,
            String durationLabel,
            List<String> skills,
            boolean includesProject,
            String signatoryName,
            String signatoryTitle,
            String trainerName,
            LocalDateTime issuedAt,
            String verifyUrl,
            LocalDate periodStart,
            LocalDate periodEnd,
            Kind kind,
            String description,
            boolean honors) {

        /** Certificat sans période ni nature particulière (formation suivie avec le suivi de la plateforme). */
        public CertificateDocument(String publicId, String recipientName, String formationTitle, String durationLabel,
                                   List<String> skills, boolean includesProject, String signatoryName, String signatoryTitle,
                                   String trainerName, LocalDateTime issuedAt, String verifyUrl) {
            this(publicId, recipientName, formationTitle, durationLabel, skills, includesProject, signatoryName,
                    signatoryTitle, trainerName, issuedAt, verifyUrl, null, null, Kind.REUSSITE, null, false);
        }

        public CertificateDocument(String publicId, String recipientName, String formationTitle, String durationLabel,
                                   List<String> skills, boolean includesProject, String signatoryName, String signatoryTitle,
                                   String trainerName, LocalDateTime issuedAt, String verifyUrl,
                                   LocalDate periodStart, LocalDate periodEnd) {
            this(publicId, recipientName, formationTitle, durationLabel, skills, includesProject, signatoryName,
                    signatoryTitle, trainerName, issuedAt, verifyUrl, periodStart, periodEnd, Kind.REUSSITE, null, false);
        }
    }

    // Palette Model Technologie
    private static final Color CREAM = new Color(0xFA, 0xF7, 0xF2);
    private static final Color NAVY = new Color(0x1A, 0x3A, 0x5B);
    private static final Color BLUE = new Color(0x2F, 0x5F, 0x93);
    private static final Color SKY = new Color(0xA9, 0xC1, 0xDA);
    private static final Color ORANGE = new Color(0xD4, 0x38, 0x0D);
    private static final Color INK = new Color(0x2D, 0x37, 0x48);
    private static final Color GRAY = new Color(0x5A, 0x65, 0x78);
    private static final Color LIGHT_GRAY = new Color(0x8A, 0x93, 0xA3);
    private static final Color BORDER_LIGHT = new Color(0xE4, 0xDD, 0xD0);
    private static final Color GOLD_LIGHT = new Color(0xF8, 0xE3, 0x9A);
    private static final Color GOLD = new Color(0xD9, 0xA8, 0x3A);
    private static final Color GOLD_DARK = new Color(0xA8, 0x77, 0x1C);

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private static final String LOGO = "certificates/logo-tight.png";
    private static final String SIGNATURE = "certificates/signature.png";
    private static final String FONT_DIR = "certificates/fonts/";

    private static final float W = PageSize.A4.getHeight();   // 842
    private static final float H = PageSize.A4.getWidth();    // 595
    private static final float CX = W / 2;

    /** Les polices d'un document (embarquées, sous-ensemble des caractères utilisés). */
    private record Fonts(BaseFont title, BaseFont regular, BaseFont medium, BaseFont bold) {}

    public byte[] generate(CertificateDocument doc) {
        return generate(doc, false);
    }

    /** {@code preview} : filigrane « APERÇU » pour relire un certificat avant de le valider (jamais remis à l'apprenant). */
    public byte[] generate(CertificateDocument doc, boolean preview) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(new Rectangle(W, H), 0, 0, 0, 0);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            document.addTitle("Certificat — " + doc.recipientName());
            document.addAuthor("Model Technologie");
            document.addSubject(doc.publicId());
            document.open();
            PdfContentByte cb = writer.getDirectContent();
            Fonts fonts = loadFonts();

            drawBackground(cb);
            drawLogo(cb);
            drawSeal(cb, writer);
            drawTitle(cb, fonts, doc);
            drawRecipient(cb, fonts, doc);
            drawDescription(cb, fonts, doc);
            drawSkills(cb, fonts, doc);
            drawSignatures(cb, fonts, doc);
            drawVerification(cb, fonts, doc);
            if (preview) drawPreviewWatermark(cb, fonts);

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("Impossible de générer le certificat " + doc.publicId(), e);
        }
    }

    // ── Polices ──────────────────────────────────────────────────────

    private Fonts loadFonts() throws IOException, DocumentException {
        return new Fonts(
                font("BricolageGrotesque-ExtraBold.ttf"), font("DMSans-Regular.ttf"),
                font("DMSans-Medium.ttf"), font("DMSans-Bold.ttf"));
    }

    private BaseFont font(String file) throws IOException, DocumentException {
        try (InputStream in = new ClassPathResource(FONT_DIR + file).getInputStream()) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        }
    }

    /** Remplace ce que la police ne sait pas dessiner (lettre accentuée rare → lettre simple, sinon « ? »). */
    static String printable(BaseFont font, String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (font.charExists(c)) {
                sb.append(c);
                continue;
            }
            String plain = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
            sb.append(!plain.isEmpty() && font.charExists(plain.charAt(0)) ? plain.charAt(0) : '?');
        }
        return sb.toString();
    }

    // ── Fond : vagues, sceau, logo ───────────────────────────────────

    private void drawBackground(PdfContentByte cb) {
        cb.setColorFill(CREAM);
        cb.rectangle(0, 0, W, H);
        cb.fill();

        // Haut gauche : trois bandes qui glissent le long du bord
        cornerWave(cb, SKY, 0.55f, 300, 124);
        cornerWave(cb, BLUE, 0.92f, 250, 92);
        cornerWave(cb, NAVY, 1f, 196, 62);

        // Bas : grandes vagues sur toute la largeur
        bottomWave(cb, SKY, 0.5f, 92, 20, 70);
        bottomWave(cb, BLUE, 0.9f, 66, 14, 52);
        bottomWave(cb, NAVY, 1f, 44, 6, 36);

        // Filet orange qui suit la grande vague
        cb.saveState();
        cb.setColorStroke(ORANGE);
        cb.setLineWidth(1.4f);
        cb.moveTo(0, 79);
        cb.curveTo(W * 0.18f, 112, W * 0.34f, 62, W * 0.55f, 74);
        cb.curveTo(W * 0.74f, 86, W * 0.88f, 118, W, 96);
        cb.stroke();
        cb.restoreState();
    }

    /** Une bande du coin haut gauche : {@code across} de large le long du bord haut, {@code down} de haut le long du bord gauche. */
    private void cornerWave(PdfContentByte cb, Color color, float opacity, float across, float down) {
        cb.saveState();
        cb.setGState(opacity(opacity));
        cb.setColorFill(color);
        cb.moveTo(0, H);
        cb.lineTo(across, H);
        cb.curveTo(across * 0.75f, H - down * 0.22f, across * 0.45f, H - down * 0.25f, across * 0.28f, H - down * 0.55f);
        cb.curveTo(across * 0.14f, H - down * 0.8f, across * 0.05f, H - down * 0.95f, 0, H - down);
        cb.closePath();
        cb.fill();
        cb.restoreState();
    }

    /** Bande du bas qui monte à gauche, creuse au milieu et remonte à droite. */
    private void bottomWave(PdfContentByte cb, Color color, float opacity, float left, float mid, float right) {
        cb.saveState();
        cb.setGState(opacity(opacity));
        cb.setColorFill(color);
        cb.moveTo(0, 0);
        cb.lineTo(0, left);
        cb.curveTo(W * 0.2f, left + 34, W * 0.34f, mid - 10, W * 0.55f, mid + 6);
        cb.curveTo(W * 0.76f, mid + 22, W * 0.88f, right + 30, W, right);
        cb.lineTo(W, 0);
        cb.closePath();
        cb.fill();
        cb.restoreState();
    }

    private PdfGState opacity(float value) {
        PdfGState state = new PdfGState();
        state.setFillOpacity(value);
        state.setStrokeOpacity(value);
        return state;
    }

    private void drawLogo(PdfContentByte cb) throws IOException, DocumentException {
        try (InputStream in = new ClassPathResource(LOGO).getInputStream()) {
            Image logo = Image.getInstance(in.readAllBytes());
            logo.scaleToFit(118, 70);
            logo.setAbsolutePosition(46, H - 82 - logo.getScaledHeight());
            cb.addImage(logo);
        }
    }

    /** Sceau doré à rosace, étoile et ruban, en haut à droite. */
    private void drawSeal(PdfContentByte cb, PdfWriter writer) {
        float cx = W - 98, cy = H - 92, r = 40;

        // Rubans (derrière le sceau)
        ribbon(cb, cx - 14, cy - 18, -13, NAVY);
        ribbon(cb, cx + 14, cy - 18, 13, BLUE);

        // Rosace : disque festonné
        int bumps = 28;
        cb.saveState();
        PdfShading gold = PdfShading.simpleRadial(writer, cx - 10, cy + 12, 2, cx, cy, r + 4, GOLD_LIGHT, GOLD_DARK, true, true);
        cb.setShadingFill(new PdfShadingPattern(gold));
        for (int i = 0; i < bumps; i++) {
            double a = 2 * Math.PI * i / bumps;
            float x = (float) (cx + (r + 2.2) * Math.cos(a)), y = (float) (cy + (r + 2.2) * Math.sin(a));
            cb.circle(x, y, 4.6f);
        }
        cb.circle(cx, cy, r);
        cb.fill();
        cb.restoreState();

        // Anneau et disque central
        cb.saveState();
        cb.setColorStroke(GOLD_DARK);
        cb.setLineWidth(1f);
        cb.circle(cx, cy, r - 5);
        cb.stroke();
        PdfShading inner = PdfShading.simpleRadial(writer, cx + 6, cy + 10, 1, cx, cy, r - 7, GOLD_LIGHT, GOLD, true, true);
        cb.setShadingFill(new PdfShadingPattern(inner));
        cb.circle(cx, cy, r - 8);
        cb.fill();
        cb.restoreState();

        // Étoile
        star(cb, cx, cy - 1, 20, GOLD_DARK);
        star(cb, cx, cy + 0.6f, 19, new Color(0xFF, 0xEE, 0xB0));
    }

    private void ribbon(PdfContentByte cb, float x, float y, float angleDeg, Color color) {
        cb.saveState();
        double a = Math.toRadians(angleDeg);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        cb.concatCTM(cos, sin, -sin, cos, x, y);
        cb.setColorFill(color);
        cb.moveTo(-11, 0);
        cb.lineTo(11, 0);
        cb.lineTo(11, -58);
        cb.lineTo(0, -48);
        cb.lineTo(-11, -58);
        cb.closePath();
        cb.fill();
        cb.setColorStroke(ORANGE);
        cb.setLineWidth(1.2f);
        cb.moveTo(-11, -52);
        cb.lineTo(0, -42);
        cb.lineTo(11, -52);
        cb.stroke();
        cb.restoreState();
    }

    private void star(PdfContentByte cb, float cx, float cy, float radius, Color color) {
        cb.saveState();
        cb.setColorFill(color);
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float rad = i % 2 == 0 ? radius : radius * 0.42f;
            float x = cx + (float) (rad * Math.cos(a)), y = cy + (float) (rad * Math.sin(a));
            if (i == 0) cb.moveTo(x, y); else cb.lineTo(x, y);
        }
        cb.closePath();
        cb.fill();
        cb.restoreState();
    }

    // ── Texte ────────────────────────────────────────────────────────

    private void drawTitle(PdfContentByte cb, Fonts f, CertificateDocument doc) {
        text(cb, f.title(), 52, NAVY, 3.2f, Element.ALIGN_CENTER, CX, H - 160, "CERTIFICAT");
        text(cb, f.medium(), 13.5f, ORANGE, 5f, Element.ALIGN_CENTER, CX, H - 186, doc.kind().subtitle());
        String intro = doc.honors() ? "Ce certificat est décerné avec honneurs et félicitations à" : "Ce certificat est décerné à";
        text(cb, f.regular(), 11, GRAY, 0.3f, Element.ALIGN_CENTER, CX, H - 216, intro);
    }

    private void drawRecipient(PdfContentByte cb, Fonts f, CertificateDocument doc) {
        String name = printable(f.title(), doc.recipientName());
        // Le nom est réduit s'il ne tient pas sur une ligne
        float maxWidth = W - 2 * 90;
        float size = 44;
        while (size > 22 && f.title().getWidthPoint(name, size) > maxWidth) size -= 2;
        text(cb, f.title(), size, NAVY, 0, Element.ALIGN_CENTER, CX, H - 262, name);

        cb.saveState();
        cb.setColorStroke(ORANGE);
        cb.setLineWidth(1.6f);
        cb.moveTo(CX - 34, H - 278);
        cb.lineTo(CX + 34, H - 278);
        cb.stroke();
        cb.restoreState();
    }

    private void drawDescription(PdfContentByte cb, Fonts f, CertificateDocument doc) throws DocumentException {
        float left = CX - 270, right = CX + 270, top = H - 292, bottom = H - 360;
        for (float size = 13f; size >= 10f; size -= 0.5f) {
            ColumnText probe = new ColumnText(cb);
            probe.setSimpleColumn(left, bottom, right, top);
            probe.setLeading(size * 1.5f);
            probe.setAlignment(Element.ALIGN_CENTER);
            probe.addText(descriptionPhrase(f, doc, size));
            if (!ColumnText.hasMoreText(probe.go(true)) || size <= 10f) {
                ColumnText column = new ColumnText(cb);
                column.setSimpleColumn(left, bottom, right, top);
                column.setLeading(size * 1.5f);
                column.setAlignment(Element.ALIGN_CENTER);
                column.addText(descriptionPhrase(f, doc, size));
                column.go();
                return;
            }
        }
    }

    private Phrase descriptionPhrase(Fonts f, CertificateDocument doc, float size) {
        Font normal = new Font(f.regular(), size, Font.NORMAL, INK);
        Font strong = new Font(f.bold(), size, Font.NORMAL, new Color(0x1F, 0x29, 0x37));
        Phrase phrase = new Phrase();
        if (doc.description() != null && !doc.description().isBlank()) {
            phrase.add(new Chunk(printable(f.regular(), doc.description().trim()), normal));
            return phrase;
        }
        Kind kind = doc.kind();
        phrase.add(new Chunk(switch (kind) {
            case PARTICIPATION -> "pour avoir participé à la formation ";
            case COACHING -> "pour avoir suivi le programme de coaching ";
            case REUSSITE -> "pour avoir suivi et validé la formation ";
        }, normal));
        phrase.add(new Chunk(printable(f.bold(), doc.formationTitle()), strong));
        if (doc.durationLabel() != null && !doc.durationLabel().isBlank()) {
            phrase.add(new Chunk(" (" + printable(f.regular(), doc.durationLabel()) + ")", normal));
        }
        if (doc.periodStart() != null && doc.periodEnd() != null) {
            phrase.add(new Chunk(", du " + longDay(doc.periodStart()) + " au " + longDay(doc.periodEnd()), normal));
        }
        phrase.add(new Chunk(kind == Kind.REUSSITE && doc.includesProject() ? ", incluant un projet final évalué." : ".", normal));
        return phrase;
    }

    private void drawSkills(PdfContentByte cb, Fonts f, CertificateDocument doc) {
        if (doc.skills() == null || doc.skills().isEmpty()) return;
        String line = "Compétences : " + String.join(" · ", doc.skills().stream().limit(6).toList());
        line = printable(f.regular(), line);
        float maxWidth = 560;
        while (line.length() > 20 && f.regular().getWidthPoint(line, 9) > maxWidth) {
            line = line.substring(0, line.length() - 4).trim() + "…";
        }
        text(cb, f.regular(), 9, GRAY, 0, Element.ALIGN_CENTER, CX, H - 372, line);
    }

    private void drawSignatures(PdfContentByte cb, Fonts f, CertificateDocument doc) throws IOException, DocumentException {
        float x = 70, baseline = 142;

        try (InputStream in = new ClassPathResource(SIGNATURE).getInputStream()) {
            Image signature = Image.getInstance(in.readAllBytes());
            signature.scaleToFit(170, 44);
            signature.setAbsolutePosition(x, baseline + 4);
            cb.addImage(signature);
        }

        float blockWidth = Math.max(150, Math.max(
                f.bold().getWidthPoint(printable(f.bold(), doc.signatoryName()), 11.5f),
                f.regular().getWidthPoint(printable(f.regular(), doc.signatoryTitle()), 8.5f)));
        rule(cb, x, baseline, x + blockWidth);
        text(cb, f.bold(), 11.5f, NAVY, 0, Element.ALIGN_LEFT, x, baseline - 15, printable(f.bold(), doc.signatoryName()));
        text(cb, f.regular(), 8.5f, GRAY, 0, Element.ALIGN_LEFT, x, baseline - 28, printable(f.regular(), doc.signatoryTitle()));

        if (doc.trainerName() != null && !doc.trainerName().isBlank()) {
            float second = x + blockWidth + 34;
            float trainerWidth = Math.max(110, f.bold().getWidthPoint(printable(f.bold(), doc.trainerName()), 11.5f));
            rule(cb, second, baseline, second + trainerWidth);
            text(cb, f.bold(), 11.5f, NAVY, 0, Element.ALIGN_LEFT, second, baseline - 15, printable(f.bold(), doc.trainerName()));
            text(cb, f.regular(), 8.5f, GRAY, 0, Element.ALIGN_LEFT, second, baseline - 28, "Formateur");
        }
    }

    private void rule(PdfContentByte cb, float x0, float y, float x1) {
        cb.saveState();
        cb.setColorStroke(LIGHT_GRAY);
        cb.setLineWidth(0.7f);
        cb.moveTo(x0, y);
        cb.lineTo(x1, y);
        cb.stroke();
        cb.restoreState();
    }

    private void drawVerification(PdfContentByte cb, Fonts f, CertificateDocument doc) {
        // Boîte du QR code, en bas à droite, au-dessus des vagues
        float box = 70;
        float boxX = W - 70 - box;
        float boxY = 112;
        cb.setColorFill(Color.WHITE);
        cb.setColorStroke(BORDER_LIGHT);
        cb.setLineWidth(0.8f);
        cb.roundRectangle(boxX, boxY, box, box, 8);
        cb.fillStroke();
        drawQr(cb, doc.verifyUrl(), boxX + 7, boxY + 7, box - 14);

        float right = boxX - 14;
        text(cb, f.bold(), 8.5f, NAVY, 0.6f, Element.ALIGN_RIGHT, right, boxY + 54, "N° " + doc.publicId());
        text(cb, f.regular(), 8.5f, GRAY, 0, Element.ALIGN_RIGHT, right, boxY + 38, "Délivré le " + DAY.format(doc.issuedAt()));
        text(cb, f.regular(), 7.5f, LIGHT_GRAY, 0, Element.ALIGN_RIGHT, right, boxY + 24, "Vérifier : " + withoutScheme(doc.verifyUrl()));
    }

    private void drawQr(PdfContentByte cb, String content, float x, float y, float size) {
        try {
            BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 0));
            int n = matrix.getWidth();
            float cell = size / n;
            cb.setColorFill(NAVY);
            for (int row = 0; row < n; row++) {
                for (int col = 0; col < n; col++) {
                    if (matrix.get(col, row)) {
                        cb.rectangle(x + col * cell, y + size - (row + 1) * cell, cell + 0.15f, cell + 0.15f);
                    }
                }
            }
            cb.fill();
        } catch (com.google.zxing.WriterException e) {
            throw new IllegalStateException("QR code impossible pour " + content, e);
        }
    }

    private void drawPreviewWatermark(PdfContentByte cb, Fonts f) {
        cb.saveState();
        cb.setGState(opacity(0.16f));
        cb.beginText();
        cb.setFontAndSize(f.title(), 110);
        cb.setColorFill(ORANGE);
        double angle = Math.toRadians(28);
        cb.setTextMatrix((float) Math.cos(angle), (float) Math.sin(angle), (float) -Math.sin(angle), (float) Math.cos(angle), W * 0.16f, H * 0.2f);
        cb.showText("APERÇU");
        cb.endText();
        cb.restoreState();
        text(cb, f.bold(), 9f, ORANGE, 0.6f, Element.ALIGN_CENTER, CX, 22, "APERÇU RÉSERVÉ À L'ÉQUIPE — certificat non validé, non visible de l'apprenant");
    }

    // ── Outils ───────────────────────────────────────────────────────

    private void text(PdfContentByte cb, BaseFont font, float size, Color color, float charSpacing,
                      int align, float x, float y, String value) {
        cb.beginText();
        cb.setFontAndSize(font, size);
        cb.setColorFill(color);
        cb.setCharacterSpacing(charSpacing);
        cb.showTextAligned(align, printable(font, value), x, y, 0);
        cb.endText();
    }

    /** « 5 janvier 2027 » avec des espaces insécables : une date ne se coupe pas en fin de ligne. */
    private static String longDay(LocalDate date) {
        return LONG_DAY.format(date).replace(' ', '\u00A0');
    }

    private String withoutScheme(String url) {
        return url == null ? "" : url.replaceFirst("^https?://", "");
    }
}
