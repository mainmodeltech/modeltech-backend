<#
 Essai reel contre Cloudflare R2 (voir docs/ops/stockage-r2.md, etape 3).
 Demande les valeurs dans le terminal ; le secret est saisi masque et n'est ecrit nulle part (ni fichier, ni historique).
 Envoie 2 petites images de test dans les buckets, verifie les acces, puis les supprime.
 Usage : .\scripts\r2\live-check.ps1
#>
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..\..')

function Ask($label, $default) {
    $v = Read-Host ($label + $(if ($default) { " [$default]" } else { '' }))
    if ([string]::IsNullOrWhiteSpace($v)) { $default } else { $v.Trim() }
}

$account = Ask "Identifiant du compte Cloudflare (32 caracteres, voir R2 > Vue d'ensemble)" $null
$env:STORAGE_ENDPOINT         = "https://$account.r2.cloudflarestorage.com"
$env:STORAGE_PRESIGN_ENDPOINT = $env:STORAGE_ENDPOINT
$env:STORAGE_ACCESS_KEY       = Ask "Identifiant du jeton d'API R2 (Access Key ID)" $null
$secure = Read-Host "Secret du jeton (Secret Access Key, saisie masquee)" -AsSecureString
$env:STORAGE_SECRET_KEY       = [System.Net.NetworkCredential]::new('', $secure).Password
$env:STORAGE_BUCKET           = Ask "Bucket public" $null
$env:STORAGE_PRIVATE_BUCKET   = Ask "Bucket prive" $null
$env:STORAGE_PUBLIC_URL       = Ask "Domaine public du bucket public (avec https://)" $null
$env:STORAGE_REGION           = Ask "Region" 'auto'
$env:STORAGE_PUBLIC_URL_INCLUDES_BUCKET = 'false'
$env:R2_LIVE_CHECK            = 'true'

try {
    .\mvnw.cmd -B test "-Dtest=StorageR2LiveTest"
} finally {
    Remove-Item Env:STORAGE_SECRET_KEY, Env:STORAGE_ACCESS_KEY -ErrorAction SilentlyContinue
}
