#define AppName "Sonora"
#define AppVersion "0.1.5"
[Setup]
AppId=SonoraDesktop
AppName={#AppName}
AppVersion={#AppVersion}
DefaultDirName={localappdata}\Programs\Sonora
DefaultGroupName=Sonora
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=output
OutputBaseFilename=Sonora_Windows_v0.1.5_Setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayIcon={app}\Sonora.exe
CloseApplications=yes
RestartApplications=no
[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; Flags: unchecked
[Files]
Source: "..\publish\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
[Icons]
Name: "{group}\Sonora"; Filename: "{app}\Sonora.exe"
Name: "{autodesktop}\Sonora"; Filename: "{app}\Sonora.exe"; Tasks: desktopicon
[Run]
Filename: "{app}\Sonora.exe"; Description: "Launch Sonora"; Flags: nowait postinstall skipifsilent

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "SonoraDesktop"; Flags: uninsdeletevalue; ValueType: none
