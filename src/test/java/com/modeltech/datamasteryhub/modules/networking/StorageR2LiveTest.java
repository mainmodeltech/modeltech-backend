package com.modeltech.datamasteryhub.modules.networking;

import com.modeltech.datamasteryhub.config.StorageConfig;
import com.modeltech.datamasteryhub.config.StorageProperties;
import com.modeltech.datamasteryhub.modules.networking.service.StorageService;
import com.modeltech.datamasteryhub.modules.networking.service.impl.StorageServiceImpl;
import io.minio.MinioClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.web.MockMultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Essai RÉEL contre un stockage S3 (Cloudflare R2) : à lancer à la main, jamais en CI (désactivé sans {@code R2_LIVE_CHECK=true}).
 * Il envoie de vrais fichiers dans les vrais buckets puis les supprime. Le plus simple : {@code scripts/r2/live-check.ps1}, qui
 * demande le secret dans le terminal sans le laisser dans l'historique.
 *
 * <p>Contrôle ce que le code ne peut pas prouver seul : que {@code minio-java} s'entend avec R2 (signature, région « auto »),
 * que l'image publique se lit sans authentification par le domaine public, que le bucket privé ne se lit PAS sans lien signé,
 * et que le lien signé fonctionne sur l'adresse du compte.
 */
@EnabledIfEnvironmentVariable(named = "R2_LIVE_CHECK", matches = "true")
class StorageR2LiveTest {

    /** PNG valide de 1×1 pixel. */
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

    private static String env(String name, String fallback) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    private static StorageProperties propsFromEnv() {
        StorageProperties p = new StorageProperties();
        p.setEndpoint(env("STORAGE_ENDPOINT", null));
        p.setPublicUrl(env("STORAGE_PUBLIC_URL", null));
        p.setAccessKey(env("STORAGE_ACCESS_KEY", null));
        p.setSecretKey(env("STORAGE_SECRET_KEY", null));
        p.setBucket(env("STORAGE_BUCKET", null));
        p.setPrivateBucket(env("STORAGE_PRIVATE_BUCKET", null));
        p.setRegion(env("STORAGE_REGION", "auto"));
        p.setPresignEndpoint(env("STORAGE_PRESIGN_ENDPOINT", null));
        p.setPublicUrlIncludesBucket(Boolean.parseBoolean(env("STORAGE_PUBLIC_URL_INCLUDES_BUCKET", "false")));
        return p;
    }

    private static int status(HttpClient http, String url) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void realRoundTrip_publicImage_privateImage_signedLink_delete() throws Exception {
        StorageProperties props = propsFromEnv();
        MinioClient client = new StorageConfig(props).minioClient();   // le même client que l'application
        StorageService storage = new StorageServiceImpl(client, props);
        HttpClient http = HttpClient.newHttpClient();

        // 1. Image publique : envoyée dans le bucket public, lisible SANS authentification par le domaine public.
        StorageService.UploadResult pub = storage.upload(new MockMultipartFile("f", "a.png", "image/png", PNG), "alumni");
        System.out.println("[R2] image publique : " + pub.url());
        HttpResponse<byte[]> got = http.send(HttpRequest.newBuilder(URI.create(pub.url())).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(got.statusCode()).as("lecture anonyme de l'image publique").isEqualTo(200);
        assertThat(got.headers().firstValue("content-type").orElse("")).startsWith("image/png");
        assertThat(got.body()).isEqualTo(PNG);

        // 2. Fichier privé : envoyé dans le bucket privé, NON lisible sans lien signé.
        StorageService.UploadResult priv = storage.uploadPrivateImage(new MockMultipartFile("f", "p.png", "image/png", PNG), "payment-proofs");
        String endpoint = props.getEndpoint().replaceAll("/+$", "");
        int anonymous = status(http, endpoint + "/" + props.getEffectivePrivateBucket() + "/" + priv.objectKey());
        System.out.println("[R2] lecture anonyme du fichier privé : HTTP " + anonymous);
        assertThat(anonymous).as("le bucket privé ne doit jamais répondre sans signature").isIn(401, 403, 404);

        // 3. Lien signé : lisible, et contenu identique.
        String signed = storage.presignedGetUrl(priv.objectKey(), 5);
        System.out.println("[R2] lien signé sur : " + URI.create(signed).getHost());
        HttpResponse<byte[]> viaLink = http.send(HttpRequest.newBuilder(URI.create(signed)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(viaLink.statusCode()).as("lecture par lien signé").isEqualTo(200);
        assertThat(viaLink.body()).isEqualTo(PNG);

        // 4. Le bucket public ne se liste pas anonymement.
        int listing = status(http, endpoint + "/" + props.getBucket() + "?list-type=2");
        System.out.println("[R2] listage anonyme du bucket public : HTTP " + listing);
        assertThat(listing).isIn(401, 403, 404);

        // 5. Suppression : les deux clés disparaissent (vérifié par lien signé, hors cache du domaine public).
        storage.delete(pub.objectKey());
        storage.delete(priv.objectKey());
        assertThat(status(http, storage.presignedGetUrl(priv.objectKey(), 5))).as("fichier privé supprimé").isEqualTo(404);
        assertThat(status(http, storage.presignedGetUrl(pub.objectKey(), 5))).as("image publique supprimée").isEqualTo(404);
        System.out.println("[R2] OK : envoi, lecture publique, isolation du privé, lien signé et suppression fonctionnent.");
    }
}
