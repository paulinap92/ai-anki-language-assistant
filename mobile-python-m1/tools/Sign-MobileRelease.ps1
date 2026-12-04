# Sign an unsigned APK locally. Never upload the keystore or passwords.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$Apk,
    [string]$KeyStore = (Join-Path $HOME "language-assistant-release.jks"),
    [string]$Alias = "language-assistant",
    [string]$Sdk = "",
    [string]$Output = ""
)
$ErrorActionPreference = "Stop"
$Apk = (Resolve-Path -LiteralPath $Apk).Path
if (-not $Output) { $Output = Join-Path (Split-Path $Apk -Parent) "language-assistant-m6-signed.apk" }
if (Test-Path -LiteralPath $Output) { throw "Output already exists. Choose a new -Output path." }
if (-not $Sdk) { $Sdk = $env:ANDROID_HOME }
if (-not $Sdk) { $Sdk = $env:ANDROID_SDK_ROOT }
if (-not $Sdk) { $Sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$buildTools = Join-Path $Sdk "build-tools\35.0.0"
$zipalign = Join-Path $buildTools "zipalign.exe"
$signer = Join-Path $buildTools "apksigner.bat"
if (!(Test-Path $zipalign) -or !(Test-Path $signer)) {
    throw "Android SDK Build Tools 35.0.0 missing. Install via Android Studio SDK Manager."
}
$keytool = Get-Command keytool.exe -ErrorAction SilentlyContinue
if (-not $keytool) {
    $candidate = Join-Path $env:ProgramFiles "Android\Android Studio\jbr\bin\keytool.exe"
    if (Test-Path $candidate) { $keytool = Get-Item $candidate }
}
if (-not $keytool) { throw "JDK keytool.exe not found. Configure Java/JDK first." }
$keytoolPath = if ($keytool.Path) { $keytool.Path } else { $keytool.FullName }
if (!(Test-Path -LiteralPath $KeyStore)) {
    Write-Host "Creating YOUR private release keystore: $KeyStore"
    Write-Host "Choose a strong password when prompted. Keep a secure backup."
    & $keytoolPath -genkeypair -v -keystore $KeyStore -alias $Alias -keyalg RSA -keysize 3072 -validity 10000
    if ($LASTEXITCODE -ne 0) { throw "Keystore creation failed." }
}
Write-Host "Using your local key. Password prompts are interactive."
$aligned = Join-Path ([System.IO.Path]::GetTempPath()) ("la-" + [guid]::NewGuid().ToString() + ".apk")
try {
    & $zipalign -P 16 -f -v 4 $Apk $aligned
    if ($LASTEXITCODE -ne 0) { throw "Alignment failed." }
    & $signer sign --ks $KeyStore --ks-key-alias $Alias --out $Output $aligned
    if ($LASTEXITCODE -ne 0) { throw "Signing failed." }
    & $signer verify --verbose --print-certs $Output
    if ($LASTEXITCODE -ne 0) { throw "Signature verification failed." }
    Get-FileHash -Algorithm SHA256 -LiteralPath $Output
    Write-Host "Signed test APK: $Output"
} finally {
    if (Test-Path $aligned) { Remove-Item -LiteralPath $aligned }
}
