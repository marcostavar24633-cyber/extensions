[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$PublishDir,
    [Parameter(Mandatory)][string]$InstallerDir,
    [switch]$Signed
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$project = Join-Path $PSScriptRoot '..\ProjectManagerPro.csproj'
[xml]$projectXml = Get-Content -LiteralPath $project -Raw
$version = [string]$projectXml.Project.PropertyGroup.Version
if ($version -cnotmatch '^(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})$') {
    throw 'Expected a stable three-part Windows project version'
}
if (@($version.Split('.') | Where-Object { [int]$_ -gt 65535 }).Count -ne 0) {
    throw 'Version exceeds Windows file-version limits'
}
$publish = (Resolve-Path -LiteralPath $PublishDir).Path
$out = (New-Item -ItemType Directory -Force -Path $InstallerDir).FullName
$app = Join-Path $publish 'ProjectManagerPro.exe'
$setup = Join-Path $out "ProjectManagerPro-$version-win-x64-setup.exe"
if (-not (Test-Path -LiteralPath $app -PathType Leaf)) { throw 'Published executable missing' }
if ((Get-Item -LiteralPath $app).VersionInfo.ProductVersion -notmatch ('^' + [regex]::Escape($version) + '(?:[+.-]|$)')) {
    throw 'Published application version does not match the installer version'
}
if (Test-Path -LiteralPath $setup) { throw 'Refusing to overwrite an existing installer' }

# Pin the compiler in the workflow; do not download arbitrary tooling here.
$compiler = Join-Path ${env:ProgramFiles(x86)} 'Inno Setup 6\ISCC.exe'
if (-not (Test-Path -LiteralPath $compiler -PathType Leaf)) { throw 'Inno Setup compiler missing' }
$compilerInfo = (Get-Item -LiteralPath $compiler).VersionInfo
$fileCompilerVersion = "$($compilerInfo.FileMajorPart).$($compilerInfo.FileMinorPart).$($compilerInfo.FileBuildPart)"
$productCompilerVersion = "$($compilerInfo.ProductMajorPart).$($compilerInfo.ProductMinorPart).$($compilerInfo.ProductBuildPart)"
Write-Host "Inno Setup version: file=$fileCompilerVersion; product=$productCompilerVersion"
if ($fileCompilerVersion -cne '6.7.1' -and $productCompilerVersion -cne '6.7.1') {
    throw 'Unexpected Inno Setup compiler version'
}

$cert = $null
$pfxPath = $null
$imported = @()
$signTool = $null
function Confirm-Signer([string]$Path, [string]$Expected) {
    $signature = Get-AuthenticodeSignature -LiteralPath $Path
    if ($signature.Status -ne 'Valid' -or $null -eq $signature.SignerCertificate) {
        throw "Invalid Authenticode signature: $([IO.Path]::GetFileName($Path))"
    }
    $actual = $signature.SignerCertificate.GetCertHashString([System.Security.Cryptography.HashAlgorithmName]::SHA256)
    if ($actual -cne $Expected) { throw 'Signer certificate SHA-256 mismatch' }
}
function Sign-File([string]$Path) {
    & $signTool sign /sha1 $cert.Thumbprint /fd SHA256 /tr https://timestamp.digicert.com /td SHA256 $Path
    if ($LASTEXITCODE -ne 0) { throw 'Code signing failed' }
    Confirm-Signer $Path $expected
}

try {
    if ($Signed) {
        $expected = ([string]$env:WINDOWS_SIGNER_SHA256).ToUpperInvariant()
        if ($expected -cnotmatch '^[0-9A-F]{64}$' -or
            [string]::IsNullOrWhiteSpace($env:WINDOWS_SIGNING_PFX_BASE64) -or
            [string]::IsNullOrWhiteSpace($env:WINDOWS_SIGNING_PFX_PASSWORD)) {
            throw 'Windows signing credentials or pinned certificate missing; no unsigned fallback'
        }
        $sdk = Join-Path ${env:ProgramFiles(x86)} 'Windows Kits\10\bin'
        $signTool = Get-ChildItem -Path (Join-Path $sdk '*\x64\signtool.exe') -File |
            Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
        if (-not $signTool) { throw 'Windows SDK SignTool missing' }
        $pfxPath = Join-Path $env:RUNNER_TEMP ("autoclick-" + [guid]::NewGuid().ToString('N') + '.pfx')
        [IO.File]::WriteAllBytes($pfxPath, [Convert]::FromBase64String($env:WINDOWS_SIGNING_PFX_BASE64))
        $password = ConvertTo-SecureString $env:WINDOWS_SIGNING_PFX_PASSWORD -AsPlainText -Force
        $imported = @(Import-PfxCertificate -FilePath $pfxPath -CertStoreLocation Cert:\CurrentUser\My -Password $password)
        $matches = @($imported | Where-Object {
            $_.HasPrivateKey -and
            $_.GetCertHashString([System.Security.Cryptography.HashAlgorithmName]::SHA256) -ceq $expected
        })
        if ($matches.Count -ne 1) { throw 'Pinned signing certificate not uniquely available' }
        $cert = $matches[0]
        Sign-File $app
    }

    & $compiler "/DAppVersion=$version" "/DPublishDir=$publish" "/DInstallerDir=$out" (Join-Path $PSScriptRoot 'AutoClickPro.iss')
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $setup -PathType Leaf)) {
        throw 'Installer compilation failed'
    }
    if ($Signed) {
        Sign-File $setup
        Confirm-Signer $app $expected
        Confirm-Signer $setup $expected
    }
    $size = (Get-Item -LiteralPath $setup).Length
    if ($size -le 0 -or $size -gt 200000000) { throw 'Installer exceeds updater size policy' }
    $digest = (Get-FileHash -LiteralPath $setup -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Host "Installer $([IO.Path]::GetFileName($setup)); bytes=$size; SHA-256=$digest; signed=$Signed"
    if ($env:GITHUB_OUTPUT) {
        "version=$version" >> $env:GITHUB_OUTPUT
        "setup=$setup" >> $env:GITHUB_OUTPUT
        "sha256=$digest" >> $env:GITHUB_OUTPUT
    }
} finally {
    if ($pfxPath -and (Test-Path -LiteralPath $pfxPath)) { Remove-Item -LiteralPath $pfxPath -Force }
    # The signing job runs on an ephemeral runner. Remove imported certificates
    # without changing roots or creating trust for an untrusted certificate.
    foreach ($item in $imported) {
        $path = "Cert:\CurrentUser\My\$($item.Thumbprint)"
        if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Force }
    }
    if ($Signed) {
        Remove-Item Env:WINDOWS_SIGNING_PFX_BASE64 -ErrorAction SilentlyContinue
        Remove-Item Env:WINDOWS_SIGNING_PFX_PASSWORD -ErrorAction SilentlyContinue
    }
}
