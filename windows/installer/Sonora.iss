#define AppName "Sonora"
#define AppVersion "0.2.2"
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
OutputBaseFilename=Sonora_Windows_v0.2.2_Setup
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
Root: HKCU; Subkey: "Software\Classes\.mp3\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.flac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.ogg\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.opus\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.wav\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.m4a\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.aac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.wma\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.aiff\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.ape\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.wv\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Classes\.alac\OpenWithProgids"; ValueType: string; ValueName: "Sonora.Audio"; ValueData: ""; Flags: uninsdeletevalue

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
