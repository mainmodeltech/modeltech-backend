package com.modeltech.datamasteryhub.modules.course;

import com.modeltech.datamasteryhub.modules.course.service.CertificateShareCardRenderer;
import com.modeltech.datamasteryhub.modules.course.service.CertificateShareCardRenderer.Card;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class CertificateShareCardRendererTest {

    private final CertificateShareCardRenderer renderer = new CertificateShareCardRenderer();

    private static BufferedImage read(byte[] png) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    @Test
    void producesA1200x630Png() throws Exception {
        byte[] png = renderer.render(new Card("Aminata Diallo", "DE PARTICIPATION", "Coaching Power BI", "MT-2026-COA-00003-QQQQ", false));
        BufferedImage image = read(png);
        assertThat(image.getWidth()).isEqualTo(1200);
        assertThat(image.getHeight()).isEqualTo(630);
        // Aperçu pour contrôle à l'œil (target/ n'est pas versionné)
        Path out = Path.of("target", "share-card-preview");
        Files.createDirectories(out);
        Files.write(out.resolve("valid.png"), png);
    }

    @Test
    void revokedCardIsGrayscale() throws Exception {
        byte[] png = renderer.render(new Card("Aminata Diallo", "DE COACHING", "Coaching Power BI", "MT-2026-REV-00001-ZZZZ", true));
        BufferedImage image = read(png);
        for (int x = 0; x < image.getWidth(); x += 37) {
            for (int y = 0; y < image.getHeight(); y += 41) {
                int rgb = image.getRGB(x, y);
                assertThat((rgb >> 16) & 255).isEqualTo((rgb >> 8) & 255).isEqualTo(rgb & 255);
            }
        }
        Path out = Path.of("target", "share-card-preview");
        Files.createDirectories(out);
        Files.write(out.resolve("revoked.png"), png);
    }

    @Test
    void longNamesAndTitlesStillRender() throws Exception {
        String name = "Mamadou Abdoulaye Cheikh Ahmadou Bamba Ndiaye-Sarr Ŋ";
        String title = "Formation complète en analyse de données, modélisation décisionnelle et visualisation avec Power BI, DAX et Power Query pour les entreprises";
        byte[] png = renderer.render(new Card(name, "DE RÉUSSITE", title, "MT-2026-VBA-00042-K7QX", false));
        assertThat(read(png).getWidth()).isEqualTo(1200);
        Path out = Path.of("target", "share-card-preview");
        Files.createDirectories(out);
        Files.write(out.resolve("long.png"), png);
    }

    @Test
    void cacheReturnsTheSameBytesForTheSameCard() {
        Card card = new Card("Aminata Diallo", "DE RÉUSSITE", "Power BI", "MT-2026-X-00001-AAAA", false);
        assertThat(renderer.renderCached(card)).isSameAs(renderer.renderCached(card));
    }

    @Test
    void cacheIsBounded() {
        byte[] first = renderer.renderCached(new Card("N0", "DE RÉUSSITE", "F", "ID0", false));
        for (int i = 1; i <= 205; i++) renderer.renderCached(new Card("N" + i, "DE RÉUSSITE", "F", "ID" + i, false));
        // La plus ancienne a été évincée : un nouvel appel recalcule (autre tableau, même contenu)
        assertThat(renderer.renderCached(new Card("N0", "DE RÉUSSITE", "F", "ID0", false))).isNotSameAs(first);
    }
}
