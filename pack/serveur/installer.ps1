# Installe le serveur Terres brisées sous Windows.
param(
    [switch]$AccepteEula,
    [string]$Memoire = "6G"
)
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
Set-Location -LiteralPath $PSScriptRoot

$neoforge = "@NEOFORGE@"
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Erreur($message) {
    Write-Host "Erreur : $message" -ForegroundColor Red
    exit 1
}

function Telecharger($url, $cible) {
    for ($essai = 1; $essai -le 3; $essai++) {
        try {
            Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $cible -UserAgent "terres-brisees"
            return
        } catch {
            if ($essai -eq 3) { Erreur "impossible de télécharger $url" }
            Start-Sleep -Seconds 3
        }
    }
}

function Empreinte($fichier) {
    (Get-FileHash -LiteralPath $fichier -Algorithm SHA512).Hash.ToLowerInvariant()
}

function Ecrire($fichier, $texte) {
    [System.IO.File]::WriteAllText((Join-Path $PSScriptRoot $fichier), $texte, $utf8)
}

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    Erreur "Java est introuvable. Installez Java 25."
}
$sortie = cmd /c "java -XshowSettings:properties -version 2>&1"
$version = 0
foreach ($ligne in $sortie) {
    if ($ligne -match "java\.specification\.version = (\d+)") { $version = [int]$Matches[1] }
}
if ($version -lt 25) { Erreur "Java 25 ou plus récent est nécessaire (version trouvée : $version)." }
Write-Host "Java $version trouvé."

$argsNeo = "libraries\net\neoforged\neoforge\$neoforge\win_args.txt"
if (-not (Test-Path -LiteralPath $argsNeo)) {
    Write-Host "Installation de NeoForge $neoforge..."
    $installeur = "neoforge-$neoforge-installer.jar"
    Telecharger "https://maven.neoforged.net/releases/net/neoforged/neoforge/$neoforge/$installeur" $installeur
    cmd /c "java -jar $installeur --installServer > installation-neoforge.log 2>&1"
    if ($LASTEXITCODE -ne 0) { Erreur "l'installation de NeoForge a échoué. Consultez installation-neoforge.log." }
    Remove-Item -LiteralPath $installeur -Force
    Remove-Item -LiteralPath "$installeur.log" -Force -ErrorAction SilentlyContinue
}
if (-not (Test-Path -LiteralPath $argsNeo)) { Erreur "NeoForge n'a pas été installé." }
Write-Host "NeoForge $neoforge installé."

New-Item -ItemType Directory -Force -Path mods | Out-Null
foreach ($ligne in Get-Content -LiteralPath "mods-serveur.txt") {
    if (-not $ligne.Trim()) { continue }
    $fichier, $url, $sha = $ligne.Trim() -split " "
    $cible = Join-Path "mods" $fichier
    if ((Test-Path -LiteralPath $cible) -and ((Empreinte $cible) -eq $sha)) {
        Write-Host "Déjà présent : $fichier"
        continue
    }
    Write-Host "Téléchargement : $fichier"
    $partiel = "$cible.part"
    Telecharger $url $partiel
    if ((Empreinte $partiel) -ne $sha) {
        Remove-Item -LiteralPath $partiel -Force
        Erreur "le fichier $fichier est corrompu."
    }
    Move-Item -LiteralPath $partiel -Destination $cible -Force
}

if (-not ((Test-Path -LiteralPath "user_jvm_args.txt") -and (Select-String -LiteralPath "user_jvm_args.txt" -Pattern "^-Xmx" -Quiet))) {
    Ecrire "user_jvm_args.txt" "-Xms2G`r`n-Xmx$Memoire`r`n"
}
if (-not (Test-Path -LiteralPath "server.properties")) {
    Copy-Item -LiteralPath "serveur.properties.modele" -Destination "server.properties"
}

if (-not ((Test-Path -LiteralPath "eula.txt") -and (Select-String -LiteralPath "eula.txt" -Pattern "^eula=true" -Quiet))) {
    $accepte = [bool]$AccepteEula
    if (-not $accepte) {
        Write-Host ""
        Write-Host "Pour lancer un serveur Minecraft, vous devez accepter le contrat de licence de Minecraft :"
        Write-Host "https://aka.ms/MinecraftEULA"
        $reponse = Read-Host "Acceptez-vous ce contrat ? (oui/non)"
        $accepte = $reponse -match "^(o|oui)$"
    }
    if ($accepte) {
        Ecrire "eula.txt" "eula=true`r`n"
    } else {
        Ecrire "eula.txt" "eula=false`r`n"
        Erreur "contrat refusé. Relancez installer.bat pour l'accepter."
    }
}

Write-Host ""
Write-Host "Installation terminée. Lancez le serveur avec demarrer.bat."
