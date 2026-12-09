# Stockage des fichiers sur Cloudflare R2

MinIO n'est plus maintenu (édition communautaire archivée, plus d'images officielles ni de correctifs). Les fichiers du site passent sur **Cloudflare R2** : compatible S3, 10 Go gratuits, **aucun frais de sortie**, et le DNS de `model-technologie.com` est déjà chez Cloudflare.

Le code parle S3 standard (`minio-java`). Aucune migration de données applicative n'est nécessaire : tout se règle par variables d'environnement.

## Ce qui change

| | Avant (MinIO) | Après (R2) |
|---|---|---|
| Buckets | 1 (`media`), lecture publique limitée à 4 dossiers | **2** : public (images du site) et privé (justificatifs, rendus d'apprenants) |
| Qui décide du bucket | — | **Le dossier de la clé** (`StorageProperties.bucketFor`), jamais l'appelant |
| URL publique | `<domaine>/media/<clé>` | `<domaine>/<clé>` (domaine dédié au bucket public) |
| Fichiers privés | lien signé sur le domaine public | lien signé sur l'adresse S3 du compte (`<id>.r2.cloudflarestorage.com`) |
| Création des buckets | automatique au démarrage | à la main dans Cloudflare (`STORAGE_BOOTSTRAP_BUCKETS=false`) |

Dossiers **publics** (bucket public) : `alumni/`, `partners/`, `projects/screenshots/`, `projects/covers/`. Tout le reste est **privé** : `payment-proofs/`, `coaching-proofs/`, `sim-order-proofs/`, `projects/<id-formation>/` (rendus d'apprenants).

Garde-fous du code : un envoi « public » vers un dossier privé, ou un envoi « privé » vers un dossier public, est **refusé** (jamais de justificatif dans le bucket public par erreur).

## 1. Cloudflare (une seule fois par environnement)

1. **R2 > Créer un bucket** ×2 : un public, un privé. Exemple staging : `modeltech-staging-public`, `modeltech-staging-private`. Emplacement : automatique.
2. **Bucket public > Paramètres > Domaines personnalisés > Ajouter** : `files-staging.model-technologie.com` (le nom `media-staging…` sert encore MinIO). Laisser **désactivé** l'accès public `r2.dev` (limité en débit, réservé au développement).
3. **Bucket privé** : ne lui attacher **aucun** domaine, **aucun** accès public.
4. **R2 > Gérer les jetons d'API > Créer** : permission « Lecture et écriture d'objets », **limitée aux deux buckets**. Noter l'identifiant et le secret (affichés une seule fois). Ne jamais les coller dans une conversation, un ticket ou un fichier versionné.
5. Noter l'**identifiant du compte** (R2 > Vue d'ensemble). L'adresse S3 est `https://<id>.r2.cloudflarestorage.com`.

## 2. Variables d'environnement

Dans Dokploy (staging), ajouter **ensemble** (voir `.env.staging.example`) :

```
STORAGE_ENDPOINT=https://<id-du-compte>.r2.cloudflarestorage.com
STORAGE_PRESIGN_ENDPOINT=https://<id-du-compte>.r2.cloudflarestorage.com
STORAGE_ACCESS_KEY=<identifiant du jeton>
STORAGE_SECRET_KEY=<secret du jeton>
STORAGE_BUCKET=modeltech-staging-public
STORAGE_PRIVATE_BUCKET=modeltech-staging-private
STORAGE_REGION=auto
STORAGE_PUBLIC_URL=https://files-staging.model-technologie.com
STORAGE_PUBLIC_URL_INCLUDES_BUCKET=false
STORAGE_BOOTSTRAP_BUCKETS=false
```

Sans ces variables, rien ne change : l'application retombe sur `MINIO_*`.

## 3. Essai réel avant de basculer

Depuis le dossier du backend, dans un terminal PowerShell :

```powershell
.\scripts\r2\live-check.ps1
```

Le script demande les valeurs (le secret est saisi masqué, jamais écrit), envoie deux petites images de test dans les vrais buckets puis les supprime. Il vérifie :

- l'image publique se lit **sans authentification** par le domaine public ;
- le fichier privé répond 401/403/404 **sans signature** ;
- le lien signé fonctionne sur l'adresse du compte, contenu identique ;
- le bucket public ne se **liste** pas anonymement ;
- la suppression fonctionne.

Si l'essai échoue sur la signature ou la région (`minio-java` n'est pas un client documenté par Cloudflare), essayer `STORAGE_REGION=us-east-1` ; à défaut, plan B : remplacer le client par le SDK AWS v2 (documenté par Cloudflare), sans changer l'interface `StorageService`.

## 4. Bascule du staging

1. Ajouter les variables (§2), redéployer.
2. Choisir : **repartir à zéro** (staging = données de test, rien à copier) ou **copier** les fichiers existants :
   - public : `alumni/`, `partners/`, `projects/screenshots/`, `projects/covers/` → bucket public ;
   - privé : tout le reste → bucket privé.

   Outil au choix (`mc mirror` est déjà dans l'image MinIO ; `rclone` est une alternative) : **ne jamais copier un dossier privé vers le bucket public**.

   **Variante « repartir à zéro »** (choix retenu pour le staging) : ne rien copier. Les anciennes URL restent en base mais pointent vers MinIO et n'affichent plus rien. Pour ne pas laisser d'images cassées sur le site, les effacer (les renvoyer ensuite depuis l'admin) :

   ```sql
   BEGIN;
   UPDATE alumni              SET photo_url       = NULL WHERE photo_url       LIKE 'https://media-staging.model-technologie.com/media/%';
   UPDATE projects            SET cover_image_url = NULL WHERE cover_image_url LIKE 'https://media-staging.model-technologie.com/media/%';
   DELETE FROM project_screenshots                        WHERE photo_url       LIKE 'https://media-staging.model-technologie.com/media/%';
   UPDATE partners            SET logo_url = NULL, logo_object_key = NULL WHERE logo_url LIKE 'https://media-staging.model-technologie.com/media/%';
   -- COMMIT;  (ou ROLLBACK;)
   ```

   Les justificatifs de paiement de test dont le fichier n'existe plus dans R2 donneront un lien signé qui répond 404 : sans conséquence sur le staging.
3. Si les fichiers sont conservés, réécrire les URL enregistrées en base (l'ancien préfixe contient le nom de bucket, le nouveau non) :

   ```sql
   -- Adapter les deux valeurs. À exécuter dans une transaction, vérifier le nombre de lignes avant COMMIT.
   BEGIN;
   UPDATE alumni              SET photo_url       = replace(photo_url,       'https://media-staging.model-technologie.com/media/', 'https://files-staging.model-technologie.com/') WHERE photo_url       LIKE 'https://media-staging.model-technologie.com/media/%';
   UPDATE projects            SET cover_image_url = replace(cover_image_url, 'https://media-staging.model-technologie.com/media/', 'https://files-staging.model-technologie.com/') WHERE cover_image_url LIKE 'https://media-staging.model-technologie.com/media/%';
   UPDATE project_screenshots SET photo_url       = replace(photo_url,       'https://media-staging.model-technologie.com/media/', 'https://files-staging.model-technologie.com/') WHERE photo_url       LIKE 'https://media-staging.model-technologie.com/media/%';
   UPDATE partners            SET logo_url        = replace(logo_url,        'https://media-staging.model-technologie.com/media/', 'https://files-staging.model-technologie.com/') WHERE logo_url        LIKE 'https://media-staging.model-technologie.com/media/%';
   -- COMMIT;  (ou ROLLBACK;)
   ```

   Les fichiers privés n'ont rien à réécrire : la base ne garde que leur clé.
4. Contrôles (recette) : une photo d'alumni s'affiche sur le site ; un justificatif de paiement s'ouvre depuis l'admin (lien signé) ; l'envoi d'une nouvelle image fonctionne ; les journaux ne montrent aucune erreur `Erreur upload`.

## 5. Retour arrière

Supprimer les variables `STORAGE_*` et redéployer : l'application retombe sur MinIO (laissé en service pendant toute la période d'essai). Les fichiers envoyés pendant l'essai restent dans R2.

## 6. Production

Mêmes étapes avec des buckets dédiés (`modeltech-prod-public`, `modeltech-prod-private`), un domaine public dédié, **un jeton d'API distinct de celui du staging**, et une copie préalable des fichiers (§4). Prévoir la sauvegarde hors serveur (R2 ne remplace pas une sauvegarde : une suppression y est définitive) : copie périodique du bucket privé vers un second fournisseur, par exemple Backblaze B2 (10 Go gratuits).

## Limites et coûts à connaître

- Gratuit jusqu'à 10 Go stockés, 1 M d'opérations d'écriture et 10 M de lectures par mois ; au-delà 0,015 $/Go/mois, sorties gratuites ([tarifs](https://developers.cloudflare.com/r2/pricing)).
- Le domaine public passe par le cache Cloudflare : une image supprimée peut rester servie quelques minutes.
- L'accès public de R2 se règle par bucket, pas par dossier : c'est pourquoi la séparation public/privé se fait par **deux buckets**.
- Les liens signés ne fonctionnent que sur l'adresse S3 du compte, jamais sur le domaine personnalisé.
