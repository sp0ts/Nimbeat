; Instalador de Nimbeat Lab (Inno Setup). Se instala solo para el usuario, sin pedir permisos de administrador.
; Uso: iscc /DOrigen=<carpeta publicada> /DVersion=0.1.0 instalador.iss
[Setup]
AppId={{6E0C1C0B-5C57-4C5E-9C4B-7A1D7C0E2F31}
AppName=Nimbeat Lab
AppVersion={#Version}
AppPublisher=Nimbeat
DefaultDirName={localappdata}\Programs\Nimbeat Lab
DefaultGroupName=Nimbeat
PrivilegesRequired=lowest
DisableProgramGroupPage=yes
DisableDirPage=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0.19041
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
SetupIconFile=Nimbeat.Lab\Assets\nimbeat.ico
UninstallDisplayIcon={app}\NimbeatLab.exe
OutputDir=salida
OutputBaseFilename=NimbeatLab-{#Version}-instalador

[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"

[Files]
Source: "{#Origen}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; Excludes: "*.pdb"

[Icons]
Name: "{group}\Nimbeat Lab"; Filename: "{app}\NimbeatLab.exe"

[Run]
Filename: "{app}\NimbeatLab.exe"; Description: "Abrir Nimbeat Lab"; Flags: nowait postinstall skipifsilent
