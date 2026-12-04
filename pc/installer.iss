; Inno Setup 6 installer script for Pol 3.0 (Windows)
; Build after running: python pc/build_exe.py

#define MyAppName "Pol"
#define MyAppVersion "3.0.0"
#define MyAppExeName "Pol.exe"
#define MyAppAUMID "Pol.PhoneBridge"

[Setup]
AppId={{8D7B2378-634A-4A9E-9A4B-19A0D27B8F02}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
DefaultDirName={localappdata}\Programs\{#MyAppName}
DefaultGroupName={#MyAppName}
PrivilegesRequired=lowest
OutputDir=..\dist
OutputBaseFilename=Pol-Setup-{#MyAppVersion}
SetupIconFile=pol\pol-glass.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern

[Tasks]
Name: "autostart"; Description: "Start Pol automatically with Windows"; Flags: checkedonce
Name: "desktopicon"; Description: "Create a Desktop shortcut"; Flags: unchecked

[Files]
Source: "dist\Pol\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{userprograms}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; AppUserModelID: "{#MyAppAUMID}"; IconFilename: "{app}\_internal\pol\pol-glass.ico"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon; IconFilename: "{app}\_internal\pol\pol-glass.ico"

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "{#MyAppName}"; ValueData: """{app}\{#MyAppExeName}"" --tray"; Flags: uninsdeletevalue; Tasks: autostart

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "Launch Pol"; Flags: nowait postinstall skipifsilent
