; Instalador de Nimbeat (Inno Setup). Se instala solo para el usuario, sin pedir permisos de administrador. Los datos de la persona están
; en %LOCALAPPDATA%\Nimbeat y no se tocan al actualizar ni al quitar.
; Uso: iscc /DOrigen=<carpeta publicada> /DVersion=1.0.0 instalador.iss
[Setup]
; El identificador de la app: nunca cambia. Es lo que hace que una versión nueva se instale sobre la anterior.
AppId={{1FE4F7A2-6B0D-4E3C-9B55-2C8E0A5D7C41}
AppName=Nimbeat
AppVersion={#Version}
AppPublisher=Nimbeat
AppPublisherURL=https://github.com/sp0ts/Nimbeat
DefaultDirName={localappdata}\Programs\Nimbeat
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
SetupIconFile=Nimbeat\Assets\nimbeat.ico
UninstallDisplayIcon={app}\Nimbeat.exe
OutputDir=salida
OutputBaseFilename=Nimbeat-{#Version}-instalador

[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"
Name: "en"; MessagesFile: "compiler:Default.isl"

[CustomMessages]
es.Report=Nimbeat: guardar informe de diagnóstico
en.Report=Nimbeat: save diagnostics report
es.ReportHint=Guarda en el Escritorio un archivo para encontrar la causa de un problema, sin claves ni datos personales. Sirve aunque Nimbeat no abra.
en.ReportHint=Saves a file to the Desktop to help find the cause of a problem, without passwords or personal data. Works even if Nimbeat doesn't open.
es.Safe=Nimbeat: arranque seguro
en.Safe=Nimbeat: safe start
es.SafeHint=Abre Nimbeat sin fuentes ni salida de audio.
en.SafeHint=Opens Nimbeat with no sources and no audio output.

[Files]
Source: "{#Origen}\*"; DestDir: "{app}"; Flags: recursesubdirs ignoreversion; Excludes: "*.pdb"

[Icons]
Name: "{group}\Nimbeat"; Filename: "{app}\Nimbeat.exe"
Name: "{group}\{cm:Report}"; Filename: "{app}\Nimbeat.exe"; Parameters: "--diagnostico"; Comment: "{cm:ReportHint}"
Name: "{group}\{cm:Safe}"; Filename: "{app}\Nimbeat.exe"; Parameters: "--seguro"; Comment: "{cm:SafeHint}"

[Run]
Filename: "{app}\Nimbeat.exe"; Description: "{cm:LaunchProgram,Nimbeat}"; Flags: nowait postinstall skipifsilent
