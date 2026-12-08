#define AppName "Sonora"
#define AppVersion "0.3.5"
[Setup]
AppId=SonoraDesktop
AppName={#AppName}
AppVersion={#AppVersion}
DefaultDirName={localappdata}\Programs\Sonora
DefaultGroupName=Sonora
PrivilegesRequired=lowest
MinVersion=10.0.19041
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=output
OutputBaseFilename=Sonora_Windows_v0.3.5_Setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
SetupIconFile=..\Sonora\Sonora.ico
UninstallDisplayIcon={app}\Sonora.exe
CloseApplications=yes
ChangesAssociations=yes
RestartApplications=no
ShowLanguageDialog=no
LanguageDetectionMethod=none

[Languages]
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"

[Tasks]
Name: "desktopicon"; Description: "Создать ярлык на рабочем столе"

[InstallDelete]
Type: files; Name: "{app}\hostfxr.dll"
Type: files; Name: "{app}\hostpolicy.dll"
Type: files; Name: "{app}\coreclr.dll"
Type: files; Name: "{app}\clrjit.dll"
Type: files; Name: "{app}\System.Private.CoreLib.dll"

[Files]
Source: "..\publish\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Sonora"; Filename: "{app}\Sonora.exe"; IconFilename: "{app}\Sonora.exe"
Name: "{autodesktop}\Sonora"; Filename: "{app}\Sonora.exe"; IconFilename: "{app}\Sonora.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\Sonora.exe"; Description: "Запустить Sonora"; Flags: nowait postinstall skipifsilent

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "SonoraDesktop"; Flags: uninsdeletevalue; ValueType: none

Root: HKCU; Subkey: "Software\Classes\Sonora.Audio"; ValueType: string; ValueData: "Музыкальный файл Sonora"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\Sonora.Audio\DefaultIcon"; ValueType: string; ValueData: "{app}\Sonora.exe,0"
Root: HKCU; Subkey: "Software\Classes\Sonora.Audio\shell\open\command"; ValueType: string; ValueData: """{app}\Sonora.exe"" ""%1"""
Root: HKCU; Subkey: "Software\RegisteredApplications"; ValueType: string; ValueName: "Sonora"; ValueData: "Software\Sonora\Capabilities"; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities"; ValueType: string; ValueName: "ApplicationName"; ValueData: "Sonora"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Sonora\Capabilities"; ValueType: string; ValueName: "ApplicationDescription"; ValueData: "Музыкальный плеер Sonora"
Root: HKCU; Subkey: "Software\Sonora\Capabilities"; ValueType: string; ValueName: "ApplicationIcon"; ValueData: "{app}\Sonora.exe,0"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe"; ValueType: string; ValueName: "FriendlyAppName"; ValueData: "Sonora"; Flags: uninsdeletekey
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\shell\open\command"; ValueType: string; ValueData: """{app}\Sonora.exe"" ""%1"""
Root: HKCU; Subkey: "Software\Classes\.mp3\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp3"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mp3"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mp2\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp2"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mp2"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mpa\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mpa"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mpa"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.flac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".flac"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".flac"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.ogg\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ogg"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".ogg"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.oga\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".oga"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".oga"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.opus\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".opus"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".opus"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.spx\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".spx"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".spx"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.wav\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wav"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".wav"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.wave\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wave"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".wave"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.bwf\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".bwf"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".bwf"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.rf64\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".rf64"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".rf64"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.m4a\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".m4a"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".m4a"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.m4b\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".m4b"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".m4b"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.m4r\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".m4r"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".m4r"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.aac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".aac"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".aac"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.adts\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".adts"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".adts"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.alac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".alac"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".alac"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.wma\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wma"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".wma"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.asf\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".asf"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".asf"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.aiff\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".aiff"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".aiff"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.aif\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".aif"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".aif"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.aifc\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".aifc"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".aifc"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.ape\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ape"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".ape"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.wv\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wv"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".wv"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.tta\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".tta"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".tta"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.tak\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".tak"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".tak"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mpc\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mpc"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mpc"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mpp\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mpp"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mpp"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mp+\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp+"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mp+"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.dsf\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".dsf"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".dsf"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.dff\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".dff"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".dff"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.ac3\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ac3"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".ac3"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.eac3\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".eac3"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".eac3"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.ec3\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ec3"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".ec3"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.dts\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".dts"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".dts"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.dtshd\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".dtshd"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".dtshd"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mka\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mka"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mka"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mp4\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp4"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mp4"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mov\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mov"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mov"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.amr\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".amr"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".amr"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.awb\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".awb"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".awb"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.3ga\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".3ga"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".3ga"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.3gp\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".3gp"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".3gp"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.3g2\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".3g2"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".3g2"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.caf\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".caf"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".caf"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.au\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".au"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".au"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.snd\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".snd"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".snd"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.voc\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".voc"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".voc"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.ra\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ra"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".ra"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.rm\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".rm"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".rm"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mod\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mod"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mod"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.xm\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".xm"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".xm"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.s3m\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".s3m"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".s3m"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.it\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".it"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".it"; ValueData: ""
Root: HKCU; Subkey: "Software\Classes\.mtm\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Sonora\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mtm"; ValueData: "Sonora.Audio"
Root: HKCU; Subkey: "Software\Classes\Applications\Sonora.exe\SupportedTypes"; ValueType: string; ValueName: ".mtm"; ValueData: ""

[Code]
function DesktopRuntimeInstalled: Boolean;
var
  Root, Shared: String;
  FindRec: TFindRec;
begin
  Result := False;
  if not RegQueryStringValue(HKLM64, 'SOFTWARE\dotnet\Setup\InstalledVersions\x64', 'InstallLocation', Root) then
    Root := ExpandConstant('{commonpf64}\dotnet');
  Shared := AddBackslash(Root) + 'shared\Microsoft.WindowsDesktop.App\';
  if FindFirst(Shared + '10.*', FindRec) then
  begin
    try
      repeat
        if FileExists(Shared + FindRec.Name + '\PresentationFramework.dll') and
           FileExists(AddBackslash(Root) + 'shared\Microsoft.NETCore.App\' + FindRec.Name + '\System.Private.CoreLib.dll') then
        begin
          Result := True;
          Break;
        end;
      until not FindNext(FindRec);
    finally
      FindClose(FindRec);
    end;
  end;
end;

function InitializeSetup(): Boolean;
var
  ErrorCode: Integer;
begin
  Result := DesktopRuntimeInstalled;
  if not Result then
  begin
    if not WizardSilent then
      if MsgBox('Для Sonora необходим Microsoft .NET Desktop Runtime 10 (x64).' + #13#10 +
        'Этот компонент устанавливается один раз и используется другими приложениями Windows.' + #13#10 +
        'Открыть официальную страницу Microsoft? После установки компонента запустите установщик Sonora повторно.',
        mbConfirmation, MB_YESNO) = IDYES then
        ShellExec('open', 'https://dotnet.microsoft.com/ru-ru/download/dotnet/10.0', '', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
  end;
end;
