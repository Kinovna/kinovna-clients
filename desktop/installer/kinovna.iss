; Kinovna installer for Windows (Inno Setup 6 or 7). Built by scripts/build-installer.mjs:
;   ISCC /DAppVersion=0.1.18 /DSourceDir=<target>\release /DOutputDir=<folder> kinovna.iss
; Installs for the current user (no UAC) into %LOCALAPPDATA%\Kinovna – same as the previous
; Tauri NSIS installer, which uninstalls itself during installation (app data is kept).

#ifndef AppVersion
  #error Missing /DAppVersion
#endif
#ifndef SourceDir
  #error Missing /DSourceDir (folder with kinovna-desktop.exe, mpv\ and mpv-config\)
#endif
#ifndef OutputDir
  #define OutputDir "."
#endif
#define AppExe "kinovna-desktop.exe"

[Setup]
AppId={{36DFD9C5-B3BF-41FA-9ADD-E6D38924B6C3}
AppName=Kinovna
AppVersion={#AppVersion}
AppVerName=Kinovna {#AppVersion}
AppPublisher=Kinovna
AppPublisherURL=https://github.com/Kinovna/kinovna-releases
VersionInfoVersion={#AppVersion}
DefaultDirName={localappdata}\Kinovna
DisableDirPage=auto
DisableProgramGroupPage=yes
DisableReadyPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
OutputDir={#OutputDir}
OutputBaseFilename=kinovna-desktop-{#AppVersion}-windows-x64-setup
SetupIconFile=..\src-tauri\icons\icon.ico
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName=Kinovna
WizardStyle=modern
Compression=lzma2/max
SolidCompression=yes
CloseApplications=force
RestartApplications=no
ShowLanguageDialog=auto
LanguageDetectionMethod=uilanguage

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"
Name: "cs"; MessagesFile: "compiler:Languages\Czech.isl"
Name: "sk"; MessagesFile: "compiler:Languages\Slovak.isl"

[CustomMessages]
en.WebView2Missing=Kinovna needs Microsoft Edge WebView2. It will be downloaded and installed now.
cs.WebView2Missing=Kinovna potřebuje Microsoft Edge WebView2. Teď se stáhne a nainstaluje.
sk.WebView2Missing=Kinovna potrebuje Microsoft Edge WebView2. Teraz sa stiahne a nainštaluje.
en.WebView2Failed=WebView2 could not be installed (%1). Kinovna will not start without it.
cs.WebView2Failed=WebView2 se nepodařilo nainstalovat (%1). Bez něj Kinovna nepoběží.
sk.WebView2Failed=WebView2 sa nepodarilo nainštalovať (%1). Bez neho Kinovna nepobeží.
en.RemovingOld=Removing the previous version…
cs.RemovingOld=Odebírá se předchozí verze…
sk.RemovingOld=Odstraňuje sa predchádzajúca verzia…

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#SourceDir}\{#AppExe}"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#SourceDir}\mpv\*"; DestDir: "{app}\mpv"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#SourceDir}\mpv-config\*"; DestDir: "{app}\mpv-config"; Flags: ignoreversion recursesubdirs createallsubdirs

[InstallDelete]
; mpv files from the previous version (a different mpv build may have different libraries)
Type: filesandordirs; Name: "{app}\mpv"
Type: filesandordirs; Name: "{app}\mpv-config"

[Icons]
Name: "{autoprograms}\Kinovna"; Filename: "{app}\{#AppExe}"
Name: "{autodesktop}\Kinovna"; Filename: "{app}\{#AppExe}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppExe}"; Description: "{cm:LaunchProgram,Kinovna}"; Flags: nowait postinstall skipifsilent
; update from the app (the Tauri updater passes /UPDATE, the app exited before installation) – launch
; again; any other silent install (/SILENT without /UPDATE) does not launch the app
Filename: "{app}\{#AppExe}"; Flags: nowait; Check: IsAppUpdate

[Code]
const
  WebView2Guid = '{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}';
  NsisKey = 'Software\Microsoft\Windows\CurrentVersion\Uninstall\Kinovna';

function WebView2Installed: Boolean;
var
  Version: String;
begin
  Result :=
    (RegQueryStringValue(HKLM, 'SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\' + WebView2Guid, 'pv', Version) and (Version <> '') and (Version <> '0.0.0.0')) or
    (RegQueryStringValue(HKLM, 'SOFTWARE\Microsoft\EdgeUpdate\Clients\' + WebView2Guid, 'pv', Version) and (Version <> '') and (Version <> '0.0.0.0')) or
    (RegQueryStringValue(HKCU, 'Software\Microsoft\EdgeUpdate\Clients\' + WebView2Guid, 'pv', Version) and (Version <> '') and (Version <> '0.0.0.0'));
end;

function InstallWebView2: String;
var
  Code: Integer;
begin
  Result := '';
  try
    DownloadTemporaryFile('https://go.microsoft.com/fwlink/p/?LinkId=2124703', 'MicrosoftEdgeWebview2Setup.exe', '', nil);
  except
    Result := GetExceptionMessage;
    Exit;
  end;
  if not Exec(ExpandConstant('{tmp}\MicrosoftEdgeWebview2Setup.exe'), '/silent /install', '', SW_HIDE, ewWaitUntilTerminated, Code) then
    Result := SysErrorMessage(Code)
  else if Code <> 0 then
    Result := Format('%d', [Code]);
end;

{ Previous NSIS installer (Tauri): uninstall silently so it does not show up twice in Programs.
  _?= keeps the uninstaller in the foreground (otherwise it copies itself to TEMP and returns immediately). }
procedure RemoveNsisInstall;
var
  Uninstaller, Location: String;
  Code: Integer;
begin
  if not RegQueryStringValue(HKCU, NsisKey, 'UninstallString', Uninstaller) then
    Exit;
  RegQueryStringValue(HKCU, NsisKey, 'InstallLocation', Location);
  Uninstaller := RemoveQuotes(Uninstaller);
  Location := RemoveQuotes(Location);
  if Location = '' then
    Location := ExtractFileDir(Uninstaller);
  if FileExists(Uninstaller) then
    Exec(Uninstaller, '/S _?=' + Location, '', SW_HIDE, ewWaitUntilTerminated, Code);
  DeleteFile(Uninstaller);
  RegDeleteKeyIncludingSubkeys(HKCU, NsisKey);
  RegDeleteKeyIncludingSubkeys(HKCU, 'Software\Kinovna\Kinovna');
end;

{ Installation launched by an in-app update (tauri-plugin-updater adds the /UPDATE switch). }
function IsAppUpdate: Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 1 to ParamCount do
    if CompareText(ParamStr(I), '/UPDATE') = 0 then
      Result := True;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  Error: String;
begin
  Result := '';
  if RegKeyExists(HKCU, NsisKey) then
  begin
    WizardForm.PreparingLabel.Caption := CustomMessage('RemovingOld');
    RemoveNsisInstall;
  end;
  if not WebView2Installed then
  begin
    if not WizardSilent then
      MsgBox(CustomMessage('WebView2Missing'), mbInformation, MB_OK);
    Error := InstallWebView2;
    if Error <> '' then
      Result := FmtMessage(CustomMessage('WebView2Failed'), [Error]);
  end;
end;
