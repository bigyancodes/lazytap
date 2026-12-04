; LazyTap PC app installer (Inno Setup 6 or newer: https://jrsoftware.org/isinfo.php)
; Don't run this by hand: double-click windows\build-installer.bat, which builds the app first.

#define AppName "LazyTap"
#define AppVersion "1.1.0"
#define AppPublisher "bigyancodes"
#define AppUrl "https://bigyancodes.github.io/lazytap/"
#define AppExe "LazyTapAgent.exe"

[Setup]
; Never change AppId: Windows uses it to recognise upgrades.
AppId={{6C4DF600-1A2B-4C3D-8E9F-4C617A795461}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppUrl}
AppSupportURL=https://github.com/bigyancodes/lazytap/issues
AppUpdatesURL=https://github.com/bigyancodes/lazytap/releases
VersionInfoVersion={#AppVersion}
DefaultDirName={autopf}\LazyTap
DisableProgramGroupPage=yes
DisableDirPage=auto
OutputDir=..\installer-output
OutputBaseFilename=LazyTap-Setup-{#AppVersion}
SetupIconFile=..\LazyTap.Agent\Assets\lazytap.ico
UninstallDisplayIcon={app}\{#AppExe}
UninstallDisplayName={#AppName}
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
; Admin rights are needed to add the firewall rule.
PrivilegesRequired=admin
UsedUserAreasWarning=no
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0.17763
; Close a running LazyTap before updating it.
CloseApplications=force
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "autostart"; Description: "Start LazyTap when Windows starts (recommended)"; GroupDescription: "Options:"
Name: "publicnet"; Description: "Also allow phones on networks Windows calls ""Public"" (tick this if your home Wi-Fi is set to Public)"; GroupDescription: "Options:"; Flags: unchecked
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
Source: "..\publish\{#AppExe}"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\LazyTap"; Filename: "{app}\{#AppExe}"
Name: "{autodesktop}\LazyTap"; Filename: "{app}\{#AppExe}"; Tasks: desktopicon

[Registry]
; Same value the app's own "Start with Windows" menu item uses.
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "LazyTap"; ValueData: """{app}\{#AppExe}"""; Tasks: autostart; Flags: uninsdeletevalue

[Run]
; Let phones reach LazyTap through Windows Firewall (replaces any older LazyTap rules).
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""LazyTap"""; Flags: runhidden waituntilterminated
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall add rule name=""LazyTap"" dir=in action=allow program=""{app}\{#AppExe}"" enable=yes profile=private,domain"; Flags: runhidden waituntilterminated; Tasks: not publicnet
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall add rule name=""LazyTap"" dir=in action=allow program=""{app}\{#AppExe}"" enable=yes profile=any"; Flags: runhidden waituntilterminated; Tasks: publicnet
Filename: "{app}\{#AppExe}"; Description: "Start LazyTap now"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/im {#AppExe} /f"; Flags: runhidden waituntilterminated; RunOnceId: "StopLazyTap"
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""LazyTap"""; Flags: runhidden waituntilterminated; RunOnceId: "RemoveFirewallRule"

[Code]
// Settings, paired phones and logs live in %LOCALAPPDATA%\LazyTap: removed only if the user says yes.
procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usPostUninstall then
  begin
    if MsgBox('Also delete LazyTap''s settings and the list of paired phones?', mbConfirmation, MB_YESNO or MB_DEFBUTTON2) = IDYES then
      DelTree(ExpandConstant('{localappdata}\LazyTap'), True, True, True);
  end;
end;
