#if Ver < EncodeVer(6,7,1,0) || Ver >= EncodeVer(6,7,2,0)
  #error Inno Setup 6.7.1 is required
#endif

#ifndef AppVersion
  #error AppVersion is required
#endif
#ifndef PublishDir
  #error PublishDir is required
#endif
#ifndef InstallerDir
  #error InstallerDir is required
#endif

[Setup]
AppId=AutoClickPro.Windows
AppName=AutoClick Pro
AppVersion={#AppVersion}
AppPublisher=AutoClick Pro
VersionInfoVersion={#AppVersion}
DefaultDirName={localappdata}\Programs\AutoClickPro
DefaultGroupName=AutoClick Pro
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#InstallerDir}
OutputBaseFilename=ProjectManagerPro-{#AppVersion}-win-x64-setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayIcon={app}\ProjectManagerPro.exe
CloseApplications=yes
RestartApplications=no
SetupLogging=yes

[Files]
Source: "{#PublishDir}\*"; DestDir: "{app}"; Excludes: "*.pdb"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\AutoClick Pro"; Filename: "{app}\ProjectManagerPro.exe"; WorkingDir: "{app}"

; Application profiles and favorites are outside {app}. Never add an
; UninstallDelete entry for LocalAppData\ProjectManagerPro.
