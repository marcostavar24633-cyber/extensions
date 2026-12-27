[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Setup,
    [Parameter(Mandatory)][string]$PublishDir
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$setupPath = (Resolve-Path -LiteralPath $Setup).Path
$expectedApp = Join-Path (Resolve-Path -LiteralPath $PublishDir).Path 'ProjectManagerPro.exe'
$install = Join-Path $env:LOCALAPPDATA 'Programs\AutoClickPro'
$profile = Join-Path $env:LOCALAPPDATA 'ProjectManagerPro'
# Run only on a clean CI runner; never replace real user data.
if ($env:GITHUB_ACTIONS -ne 'true' -or (Test-Path -LiteralPath $install) -or (Test-Path -LiteralPath $profile)) {
    throw 'Installer smoke requires a clean GitHub Actions runner'
}
$expectedHash = (Get-FileHash -LiteralPath $expectedApp -Algorithm SHA256).Hash
$profilePath = Join-Path $profile 'profile.json'
$favoritesPath = Join-Path $profile 'favorites.json'
$profileText = '{"sentinel":"preserve profile"}'
$favoritesText = '["preserve favorites"]'
function Run-Setup {
    $process = Start-Process -FilePath $setupPath -ArgumentList '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /SP-' -Wait -PassThru
    if ($process.ExitCode -ne 0) { throw "Setup exit code $($process.ExitCode)" }
    $app = Join-Path $install 'ProjectManagerPro.exe'
    if (-not (Test-Path -LiteralPath $app -PathType Leaf)) { throw 'Application not installed' }
    if ((Get-FileHash -LiteralPath $app -Algorithm SHA256).Hash -cne $expectedHash) {
        throw 'Installed executable differs from published executable'
    }
}
function Check-UserData {
    if ((Get-Content -LiteralPath $profilePath -Raw) -cne $profileText -or
        (Get-Content -LiteralPath $favoritesPath -Raw) -cne $favoritesText) {
        throw 'Installer changed or removed user settings'
    }
}
New-Item -ItemType Directory -Path $profile | Out-Null
Set-Content -LiteralPath $profilePath -Value $profileText -NoNewline
Set-Content -LiteralPath $favoritesPath -Value $favoritesText -NoNewline
Run-Setup
Check-UserData
Run-Setup # Same-version reinstall; not a claim of cross-version upgrade coverage.
Check-UserData
$uninstaller = @(Get-ChildItem -LiteralPath $install -Filter 'unins*.exe' -File)
if ($uninstaller.Count -ne 1) { throw 'Expected a single uninstaller' }
$process = Start-Process -FilePath $uninstaller[0].FullName -ArgumentList '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART' -Wait -PassThru
if ($process.ExitCode -ne 0) { throw "Uninstall exit code $($process.ExitCode)" }
if (Test-Path -LiteralPath (Join-Path $install 'ProjectManagerPro.exe')) { throw 'Executable remained after uninstall' }
Check-UserData
Write-Host 'Installer smoke passed: install, reinstall, uninstall, executable SHA-256, profile and favorites preserved.'
