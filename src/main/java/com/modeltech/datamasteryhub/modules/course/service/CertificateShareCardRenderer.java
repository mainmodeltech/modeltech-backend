package com.modeltech.datamasteryhub.modules.course.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.GradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.Map;

/**
 * Dessine l'image d'aperçu (1200 × 630) qui s'affiche quand on partage le lien d'un certificat (LinkedIn, WhatsApp…).
 * Même univers que le PDF : fond crème, vagues, sceau doré, polices de la marque. Dessinée avec Java2D : aucune dépendance en plus.
 * Un certificat révoqué est rendu en niveaux de gris avec la mention « Révoqué ».
 */
@Component
public class CertificateShareCardRenderer {

    public static final int WIDTH = 1200;
    public static final int HEIGHT = 630;

    /** Ce qui s'affiche sur l'image. */
    public record Card(String recipientName, String subtitle, String formationTitle, String publicId, boolean revoked) {}

    private static final Color CREAM = new Color(0xFA, 0xF7, 0xF2);
    private static final Color NAVY = new Color(0x1A, 0x3A, 0x5B);
    private static final Color BLUE = new Color(0x2F, 0x5F, 0x93);
    private static final Color SKY = new Color(0xA9, 0xC1, 0xDA);
    private static final Color ORANGE = new Color(0xD4, 0x38, 0x0D);
    private static final Color GRAY = new Color(0x5A, 0x65, 0x78);
    private static final Color GOLD_LIGHT = new Color(0xF8, 0xE3, 0x9A);
    private static final Color GOLD = new Color(0xD9, 0xA8, 0x3A);
    private static final Color GOLD_DARK = new Color(0xA8, 0x77, 0x1C);

    private static volatile Map<String, Font> fonts;

    private static final int CACHE_SIZE = 200;

    /** Les robots (LinkedIn, WhatsApp…) redemandent la même image : on garde les dernières, la taille est plafonnée. */
    private final Map<Card, byte[]> cache = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Card, byte[]> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    public byte[] renderCached(Card card) {
        byte[] hit = cache.get(card);
        if (hit != null) return hit;
        byte[] png = render(card);
        cache.put(card, png);
        return png;
    }

    public byte[] render(Card card) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            g.setColor(CREAM);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            drawWaves(g);
            drawLogo(g);
            drawSeal(g);
            drawTexts(g, card);
            if (card.revoked()) drawRevoked(g);

            BufferedImage out = card.revoked() ? grayscale(image) : image;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Image d'aperçu impossible pour " + card.publicId(), e);
        } finally {
            g.dispose();
        }
    }

    // ── Décor ────────────────────────────────────────────────────────

    private void drawWaves(Graphics2D g) {
        // Haut gauche
        corner(g, SKY, 0.55f, 440, 170);
        corner(g, BLUE, 0.92f, 370, 126);
        corner(g, NAVY, 1f, 290, 86);
        // Bas
        bottom(g, SKY, 0.5f, 538, 524, 506);
        bottom(g, BLUE, 0.9f, 566, 552, 538);
        bottom(g, NAVY, 1f, 590, 578, 568);
        g.setColor(ORANGE);
        g.setStroke(new BasicStroke(2.2f));
        Path2D line = new Path2D.Float();
        line.moveTo(0, 548);
        line.curveTo(WIDTH * 0.18, 502, WIDTH * 0.34, 570, WIDTH * 0.55, 552);
        line.curveTo(WIDTH * 0.74, 534, WIDTH * 0.88, 490, WIDTH, 520);
        g.draw(line);
    }

    private void corner(Graphics2D g, Color color, float alpha, float across, float down) {
        Path2D p = new Path2D.Float();
        p.moveTo(0, 0);
        p.lineTo(across, 0);
        p.curveTo(across * 0.75, down * 0.22, across * 0.45, down * 0.25, across * 0.28, down * 0.55);
        p.curveTo(across * 0.14, down * 0.8, across * 0.05, down * 0.95, 0, down);
        p.closePath();
        fill(g, p, color, alpha);
    }

    private void bottom(Graphics2D g, Color color, float alpha, float left, float mid, float right) {
        Path2D p = new Path2D.Float();
        p.moveTo(0, HEIGHT);
        p.lineTo(0, left);
        p.curveTo(WIDTH * 0.2, left - 26, WIDTH * 0.34, mid + 26, WIDTH * 0.55, mid);
        p.curveTo(WIDTH * 0.76, mid - 26, WIDTH * 0.88, right + 16, WIDTH, right);
        p.lineTo(WIDTH, HEIGHT);
        p.closePath();
        fill(g, p, color, alpha);
    }

    private void fill(Graphics2D g, Path2D p, Color color, float alpha) {
        var old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setColor(color);
        g.fill(p);
        g.setComposite(old);
    }

    private void drawLogo(Graphics2D g) throws IOException {
        try (InputStream in = new ClassPathResource("certificates/logo-tight.png").getInputStream()) {
            BufferedImage logo = ImageIO.read(in);
            int h = 104, w = Math.round(logo.getWidth() * (h / (float) logo.getHeight()));
            g.drawImage(logo, 64, 140, w, h, null);
        }
    }

    private void drawSeal(Graphics2D g) {
        float cx = 1050, cy = 150, r = 66;
        // Rubans
        ribbon(g, cx - 22, cy + 30, 13, NAVY);
        ribbon(g, cx + 22, cy + 30, -13, BLUE);
        // Rosace
        var gold = new RadialGradientPaint(cx - 18, cy - 20, r + 8, new float[]{0f, 1f}, new Color[]{GOLD_LIGHT, GOLD_DARK});
        g.setPaint(gold);
        for (int i = 0; i < 28; i++) {
            double a = 2 * Math.PI * i / 28;
            g.fill(new Ellipse2D.Double(cx + (r + 3.4) * Math.cos(a) - 7.2, cy + (r + 3.4) * Math.sin(a) - 7.2, 14.4, 14.4));
        }
        g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
        g.setColor(GOLD_DARK);
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Ellipse2D.Double(cx - (r - 8), cy - (r - 8), 2 * (r - 8), 2 * (r - 8)));
        g.setPaint(new RadialGradientPaint(cx + 10, cy - 16, r - 10, new float[]{0f, 1f}, new Color[]{GOLD_LIGHT, GOLD}));
        g.fill(new Ellipse2D.Double(cx - (r - 13), cy - (r - 13), 2 * (r - 13), 2 * (r - 13)));
        star(g, cx, cy + 2, 33, GOLD_DARK);
        star(g, cx, cy, 31, new Color(0xFF, 0xEE, 0xB0));
    }

    private void ribbon(Graphics2D g, float x, float y, double angleDeg, Color color) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(Math.toRadians(-angleDeg));
        Path2D p = new Path2D.Float();
        p.moveTo(-18, 0);
        p.lineTo(18, 0);
        p.lineTo(18, 96);
        p.lineTo(0, 80);
        p.lineTo(-18, 96);
        p.closePath();
        g.setColor(color);
        g.fill(p);
        g.setColor(ORANGE);
        g.setStroke(new BasicStroke(2f));
        Path2D v = new Path2D.Float();
        v.moveTo(-18, 87);
        v.lineTo(0, 71);
        v.lineTo(18, 87);
        g.draw(v);
        g.setTransform(old);
    }

    private void star(Graphics2D g, float cx, float cy, float radius, Color color) {
        Path2D p = new Path2D.Float();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double rad = i % 2 == 0 ? radius : radius * 0.42;
            double x = cx + rad * Math.cos(a), y = cy + rad * Math.sin(a);
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.closePath();
        g.setColor(color);
        g.fill(p);
    }

    // ── Texte ────────────────────────────────────────────────────────

    private void drawTexts(Graphics2D g, Card card) throws IOException {
        Map<String, Font> f = fonts();
        center(g, f.get("title").deriveFont(Font.PLAIN, 92f), NAVY, 7f, 232, "CERTIFICAT");
        center(g, f.get("medium").deriveFont(Font.PLAIN, 27f), ORANGE, 9f, 282, card.subtitle().toUpperCase());

        Font nameFont = f.get("title").deriveFont(Font.PLAIN, 72f);
        String name = printable(nameFont, card.recipientName());
        float size = 72f;
        while (size > 34 && width(g, nameFont.deriveFont(size), 0, name) > WIDTH - 220) size -= 2f;
        center(g, nameFont.deriveFont(size), NAVY, 0, 372, name);

        g.setColor(ORANGE);
        g.fill(new java.awt.geom.RoundRectangle2D.Float(WIDTH / 2f - 48, 396, 96, 4, 4, 4));

        // Formation : une ou deux lignes
        Font formation = f.get("bold").deriveFont(Font.PLAIN, 32f);
        String title = printable(formation, card.formationTitle());
        float lineY = 444;
        for (String line : wrap(g, formation, title, WIDTH - 260, 2)) {
            center(g, formation, new Color(0x1F, 0x29, 0x37), 0, lineY, line);
            lineY += 38;
        }

        Font small = f.get("regular").deriveFont(Font.PLAIN, 21f);
        center(g, small, GRAY, 0.4f, 520, (card.revoked() ? "Certificat révoqué" : "Certificat authentique") + "  ·  N° " + card.publicId());
        center(g, f.get("bold").deriveFont(Font.PLAIN, 21f), Color.WHITE, 1f, 596, "model-technologie.com");
    }

    private java.util.List<String> wrap(Graphics2D g, Font font, String text, int maxWidth, int maxLines) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (width(g, font, 0, candidate) <= maxWidth || current.isEmpty()) {
                current = new StringBuilder(candidate);
            } else {
                lines.add(current.toString());
                current = new StringBuilder(word);
            }
        }
        if (!current.isEmpty()) lines.add(current.toString());
        if (lines.size() > maxLines) {
            lines = new java.util.ArrayList<>(lines.subList(0, maxLines));
            String last = lines.get(maxLines - 1);
            while (last.length() > 3 && width(g, font, 0, last + "…") > maxWidth) last = last.substring(0, last.length() - 1).trim();
            lines.set(maxLines - 1, last + "…");
        }
        return lines;
    }

    private void drawRevoked(Graphics2D g) throws IOException {
        Map<String, Font> f = fonts();
        var old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.16f));
        g.setColor(ORANGE);
        g.setFont(f.get("title").deriveFont(Font.PLAIN, 190f));
        AffineTransform t = g.getTransform();
        g.rotate(Math.toRadians(-14), WIDTH / 2.0, HEIGHT / 2.0);
        String word = "RÉVOQUÉ";
        g.drawString(word, WIDTH / 2f - g.getFontMetrics().stringWidth(word) / 2f, HEIGHT / 2f + 60);
        g.setTransform(t);
        g.setComposite(old);
    }

    private float width(Graphics2D g, Font font, float tracking, String text) {
        return g.getFontMetrics(tracked(font, tracking)).stringWidth(text);
    }

    private void center(Graphics2D g, Font font, Color color, float tracking, float baseline, String text) {
        Font f = tracked(font, tracking);
        g.setFont(f);
        g.setColor(color);
        int w = g.getFontMetrics(f).stringWidth(text);
        g.drawString(text, (WIDTH - w) / 2f, baseline);
    }

    private Font tracked(Font font, float tracking) {
        return tracking == 0 ? font : font.deriveFont(Map.of(TextAttribute.TRACKING, tracking / font.getSize2D()));
    }

    /** Remplace ce que la police ne sait pas dessiner (lettre accentuée rare → lettre simple, sinon « ? »). */
    static String printable(Font font, String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (font.canDisplay(c)) {
                sb.append(c);
                continue;
            }
            String plain = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
            sb.append(!plain.isEmpty() && font.canDisplay(plain.charAt(0)) ? plain.charAt(0) : '?');
        }
        return sb.toString();
    }

    private BufferedImage grayscale(BufferedImage source) {
        BufferedImage gray = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int rgb = source.getRGB(x, y);
                int l = Math.round(0.299f * ((rgb >> 16) & 255) + 0.587f * ((rgb >> 8) & 255) + 0.114f * (rgb & 255));
                gray.setRGB(x, y, (l << 16) | (l << 8) | l);
            }
        }
        return gray;
    }

    // ── Polices (chargées une fois) ──────────────────────────────────

    private static Map<String, Font> fonts() throws IOException {
        Map<String, Font> loaded = fonts;
        if (loaded == null) {
            synchronized (CertificateShareCardRenderer.class) {
                if (fonts == null) {
                    fonts = Map.of(
                            "title", load("BricolageGrotesque-ExtraBold.ttf"),
                            "regular", load("DMSans-Regular.ttf"),
                            "medium", load("DMSans-Medium.ttf"),
                            "bold", load("DMSans-Bold.ttf"));
                }
                loaded = fonts;
            }
        }
        return loaded;
    }

    private static Font load(String file) throws IOException {
        try (InputStream in = new ClassPathResource("certificates/fonts/" + file).getInputStream()) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (FontFormatException e) {
            throw new IOException("Police illisible : " + file, e);
        }
    }
}
