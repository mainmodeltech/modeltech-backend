package com.modeltech.datamasteryhub.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.SetBucketPolicyArgs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Crée les buckets absents au démarrage (MinIO, RustFS). Sans eux, tout envoi de fichier échoue avec
 * « The specified bucket does not exist ».
 *
 * <ul>
 *   <li>Seul le bucket des fichiers publics reçoit une politique de lecture anonyme, et <b>limitée aux dossiers publics</b>
 *       ({@link StorageProperties#getPublicPrefixes()}) : les justificatifs et les rendus d'apprenants ne sont jamais lisibles
 *       sans lien signé, même en mode « un seul bucket ».</li>
 *   <li>Le bucket privé n'a aucune politique.</li>
 *   <li>N'écrase jamais la configuration d'un bucket existant.</li>
 *   <li>Désactivé par {@code storage.bootstrap-buckets=false} (Cloudflare R2 : buckets et domaine public créés dans le tableau de bord).</li>
 *   <li>Un échec est journalisé sans bloquer le démarrage.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class StorageBucketInitializer {

    private final MinioClient minioClient;
    private final StorageProperties props;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureBuckets() {
        if (!props.isBootstrapBuckets()) {
            log.info("Création automatique des buckets désactivée (storage.bootstrap-buckets=false)");
            return;
        }
        ensureBucket(props.getBucket(), publicReadPolicy(props.getBucket(), props.getPublicPrefixes()));
        String privateBucket = props.getEffectivePrivateBucket();
        if (!privateBucket.equals(props.getBucket())) {
            ensureBucket(privateBucket, null);
        }
    }

    private void ensureBucket(String bucket, String policy) {
        try {
            if (minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                return;
            }
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            if (policy != null) {
                minioClient.setBucketPolicy(SetBucketPolicyArgs.builder().bucket(bucket).config(policy).build());
                log.info("Bucket « {} » créé (lecture publique limitée aux dossiers publics)", bucket);
            } else {
                log.info("Bucket « {} » créé (privé)", bucket);
            }
        } catch (Exception e) {
            log.warn("Impossible de vérifier/créer le bucket « {} » : {}", bucket, e.getMessage());
        }
    }

    /**
     * Politique de lecture anonyme limitée aux préfixes donnés : {@code GetObject} sur {@code bucket/<préfixe>*} uniquement.
     * Ni listing, ni écriture, ni lecture des autres dossiers.
     */
    static String publicReadPolicy(String bucket, List<String> prefixes) {
        Set<String> resources = new LinkedHashSet<>();
        for (String prefix : prefixes) {
            String p = prefix.startsWith("/") ? prefix.substring(1) : prefix;
            resources.add("\"arn:aws:s3:::" + bucket + "/" + p + "*\"");
        }
        return "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Effect\":\"Allow\",\"Principal\":{\"AWS\":[\"*\"]},"
                + "\"Action\":[\"s3:GetObject\"],\"Resource\":[" + resources.stream().collect(Collectors.joining(",")) + "]}]}";
    }
}
