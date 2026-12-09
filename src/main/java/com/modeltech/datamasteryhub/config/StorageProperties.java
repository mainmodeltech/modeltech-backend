package com.modeltech.datamasteryhub.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Réglages du stockage de fichiers (préfixe « storage »), compatible S3 : MinIO, RustFS, Cloudflare R2…
 *
 * <p><b>Deux modes</b>, selon la configuration :
 * <ul>
 *   <li><b>Un seul bucket</b> (historique, MinIO) : {@code private-bucket} vide. Les fichiers publics et privés cohabitent,
 *       seuls les dossiers {@link #getPublicPrefixes()} sont lisibles anonymement (politique posée par l'initialiseur ou par
 *       {@code scripts/minio/apply-public-policy.sh}). Les URL publiques sont {@code <public-url>/<bucket>/<clé>}.</li>
 *   <li><b>Deux buckets</b> (Cloudflare R2) : {@code bucket} est le bucket public (images affichées sur le site, servi par un
 *       domaine personnalisé) et {@code private-bucket} le bucket privé (justificatifs, rendus d'apprenants : jamais public,
 *       lecture par lien signé). Les URL publiques sont alors {@code <public-url>/<clé>} ({@code public-url-includes-bucket=false}).</li>
 * </ul>
 * Quel que soit le mode, le dossier de la clé décide du bucket : voir {@link #bucketFor(String)}.
 *
 * <p>Les variables d'environnement gardent leurs noms historiques ({@code MINIO_*}) pour ne rien casser au déploiement ;
 * seuls les réglages nouveaux s'appellent {@code STORAGE_*} (voir {@code application.yml}).
 */
@Data
@Validated
@Component
@ConfigurationProperties(prefix = "storage")
public class StorageProperties {

    /** Dossiers (préfixes de clé) dont les fichiers sont publics : images affichées sur le site. Tout le reste est privé. */
    public static final List<String> DEFAULT_PUBLIC_PREFIXES =
            List.of("alumni/", "partners/", "projects/screenshots/", "projects/covers/");

    /** Adresse S3 jointe par le serveur (réseau interne Docker pour MinIO, adresse du compte pour R2). */
    @NotBlank(message = "storage.endpoint est obligatoire")
    private String endpoint;

    /**
     * Adresse publique des fichiers, accessible depuis le navigateur. Sans valeur, repli sur {@code endpoint}.
     * Ex. MinIO : https://media.model-technologie.com ; R2 : https://files.model-technologie.com (domaine du bucket public).
     */
    private String publicUrl;

    @NotBlank(message = "storage.access-key est obligatoire")
    private String accessKey;

    @NotBlank(message = "storage.secret-key est obligatoire")
    private String secretKey;

    /** Bucket des fichiers publics (et de tous les fichiers en mode « un seul bucket »). */
    @NotBlank(message = "storage.bucket est obligatoire")
    private String bucket;

    /** Bucket des fichiers privés ; vide = le même que {@code bucket} (mode historique). */
    private String privateBucket;

    /** Région S3. Vide : « us-east-1 » (MinIO). R2 : « auto » (ou « us-east-1 », selon l'essai réel). */
    private String region;

    /** Adresse pour laquelle les liens signés sont émis ; vide = {@code publicUrl}. R2 : l'adresse S3 du compte (pas le domaine public). */
    private String presignEndpoint;

    /** Vrai : les URL publiques contiennent le nom du bucket (MinIO, accès par chemin). Faux : domaine dédié au bucket (R2). */
    private boolean publicUrlIncludesBucket = true;

    /** Vrai : au démarrage, crée les buckets absents et pose la politique de lecture publique limitée. Faux sur R2 (buckets créés à la main). */
    private boolean bootstrapBuckets = true;

    /** Dossiers publics ; surchargeable, par défaut {@link #DEFAULT_PUBLIC_PREFIXES}. */
    private List<String> publicPrefixes = DEFAULT_PUBLIC_PREFIXES;

    /** Retourne publicUrl si défini, sinon endpoint. */
    public String getEffectivePublicUrl() {
        return isSet(publicUrl) ? publicUrl : endpoint;
    }

    /** Adresse de signature des liens : {@code presignEndpoint}, sinon l'adresse publique. */
    public String getEffectivePresignEndpoint() {
        return isSet(presignEndpoint) ? presignEndpoint : getEffectivePublicUrl();
    }

    /** Bucket privé effectif : {@code privateBucket}, sinon le bucket unique. */
    public String getEffectivePrivateBucket() {
        return isSet(privateBucket) ? privateBucket : bucket;
    }

    /** Région à utiliser pour signer : celle configurée, sinon « us-east-1 » (aucun appel réseau pour la découvrir). */
    public String getEffectiveRegion() {
        return isSet(region) ? region.trim() : "us-east-1";
    }

    /** Vrai si la clé est dans un dossier public (images du site). */
    public boolean isPublicKey(String objectKey) {
        if (objectKey == null) return false;
        String key = objectKey.startsWith("/") ? objectKey.substring(1) : objectKey;
        return publicPrefixes.stream().anyMatch(key::startsWith);
    }

    /** Bucket qui contient (ou doit contenir) cette clé : le dossier décide, pas l'appelant. */
    public String bucketFor(String objectKey) {
        return isPublicKey(objectKey) ? bucket : getEffectivePrivateBucket();
    }

    private static boolean isSet(String value) {
        return value != null && !value.isBlank();
    }
}
