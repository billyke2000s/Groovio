; Groovio's per-user installation. Never replace a live application's binaries.
#ifndef AppVersion
  #error AppVersion is required
#endif
#ifndef ImageSource
  #error ImageSource is required
#endif
#ifndef AppIcon
  #error AppIcon is required
#endif

[Setup]
AppId={{875B9D9B-1B25-4AA6-9B6A-6433FC9DA3BC}
AppName=Groovio
AppVersion={#AppVersion}
AppPublisher=Groovio
AppPublisherURL=https://github.com/billyke2000s/Groovio
DefaultDirName={localappdata}\Groovio\Installed
DefaultGroupName=Groovio
DisableProgramGroupPage=yes
DisableDirPage=yes
; Never inherit an older install directory from the registry.
UsePreviousAppDir=no
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputBaseFilename=Groovio-Windows-x64-Setup
SetupIconFile={#AppIcon}
UninstallDisplayIcon={code:ImageDir}\Groovio.exe
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
#ifdef WizardLarge
WizardImageFile={#WizardLarge}
#endif
#ifdef WizardSmall
WizardSmallImageFile={#WizardSmall}
#endif
AlwaysRestart=no
RestartIfNeededByRun=no
CloseApplications=no
RestartApplications=no
SetupLogging=yes

[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; Flags: unchecked

[Files]
Source: "{#ImageSource}\*"; DestDir: "{code:ImageDir}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{userprograms}\Groovio"; Filename: "{code:ImageDir}\Groovio.exe"; WorkingDir: "{code:ImageDir}"
Name: "{userdesktop}\Groovio"; Filename: "{code:ImageDir}\Groovio.exe"; WorkingDir: "{code:ImageDir}"; Tasks: desktopicon

[Run]
Filename: "{code:ImageDir}\Groovio.exe"; Description: "Open Groovio (close any older Groovio window first)"; Flags: postinstall nowait skipifsilent unchecked

[Code]
var
  ImageSuffix: String;

function InitializeSetup(): Boolean;
begin
  ImageSuffix := '{#AppVersion}-' + GetDateTimeString('yyyymmddhhnnss', '-', '-') + '-' + IntToStr(Random(1000000000));
  Log('Groovio uses a new application image for this installation: ' + ImageSuffix);
  Result := True;
end;

function ImageDir(Param: String): String;
begin
  Result := ExpandConstant('{app}') + '\images\' + ImageSuffix;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  { Refuse a destination collision instead of overwriting files in use. }
  NeedsRestart := False;
  if DirExists(ImageDir('')) then
    Result := 'The new Groovio installation directory already exists. Close Setup and open it again.'
  else
    Result := '';
end;
