# Windows: base

[Volver al índice de Windows](windows.md)

**Qué hace:** lo que toda la app usa: cómo arranca y cierra, los ajustes, las credenciales, los textos y el diagnóstico.

Rutas base: `windows/Nimbeat.Core/` (núcleo) y `windows/Nimbeat/` (app).

## Arranque

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Lo primero que corre, y con qué código termina | `Nimbeat/Program.cs` | `Main`, `ExitCode` | 18-36, 15 |
| Las opciones: `--seguro`, `--diagnostico`, `--datos`, `--muestra`, `--recorrido`… | `Shell/Options.cs` | `Options`, `Options.Parse` | 16-66, 33-57 |
| Qué carpeta de datos usa | `Shell/Options.cs` | `Options.Paths` | 60-65 |
| Dónde se guarda cada cosa | `AppPaths.cs` | `AppPaths` | 4-26 |
| Lo que vive mientras vive la app, y cerrarla | `Shell/Services.cs` | `Services`, `Services.Close` | 13-77, 69-76 |
| Excepciones de la interfaz | `Nimbeat/Program.cs` | `UiContext`, `App`, `Crash` | 50-61, 64-89, 39-43 |
| Versión, commit y claves de Tidal, que se escriben al compilar (D-132) | `Nimbeat.csproj` | `<Version>`, `WriteBuildInfo` | 7, 55 |
| Lo que se sabe del PC: Windows, salidas, cierres que anotó Windows | `Shell/SystemInfo.cs` | `SystemInfo.Windows`, `SystemInfo.AudioDevices`, `SystemInfo.CrashSaidByWindows` | 15-23, 38-52, 58-76 |

## Ajustes y credenciales

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| Todos los ajustes, su clave y su valor inicial | `Settings/AppSettings.cs` | `AppSettings` | 16-313 |
| Guardar de una vez, leer y recuperarse de un archivo dañado | `Settings/AppSettings.cs` | `Save`, `Load`, `Flush` | 244-260, 262-273, 235-240 |
| Lo que va al informe | `Settings/AppSettings.cs` | `ForReport` | 306-310 |
| Las opciones de cada ajuste, y lo que recuerda cada salida | `Settings/Choices.cs` | `ThemeMode`, `OutputProfile` | 7, 45-70 |
| Un ajuste: su valor y su aviso de cambio | `Settings/Setting.cs` | `Setting`, `Items`, `Map` | 6-26, 121-126, 134-147 |
| Contraseñas y tokens | `Settings/Credentials.cs` | `ICredentials`, `FileCredentials`, `MemoryCredentials` | 8-13, 27-81, 84-90 |
| El cifrado de Windows | `Shell/Dpapi.cs` | `Dpapi` | 11-37 |

### Cómo agregar un ajuste

1. En `AppSettings`, una propiedad `Setting<…>` y su línea en el constructor con `Flag`, `Choice`, `Text` o `Add`. Si dice algo de la persona, con `personal: true`.
2. Si es una lista de opciones, su `enum` en `Choices.cs`.
3. Se lee con `.Value`, se cambia asignando `.Value` y se escucha con `.Changed`. Se guarda solo.

Los ajustes de cada fuente no van aquí: están en su fila de la base.

## Textos

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| El idioma en uso y su cambio sin reiniciar | `Texts/Language.cs` | `Language`, `LanguageChanged`, `Use` | 7, 30, 37 |
| El espacio fino antes de » y el número junto a su unidad | `Texts/Language.cs` | `Typeset` | 79-83 |
| Los de la maqueta | `Texts/Tx.Mockup.cs` | `tab_home` | 8 |
| Mensajes que vienen de Android | `Texts/Tx.Android.cs` | `pl_couldnt_open` | 39 |
| Los propios de Windows | `Texts/Tx.Windows.cs` | `crash_title` | 19 |
| Números, kHz, dB, tamaños, tiempos y fechas | `Texts/Fmt.cs` | `Fmt` | 9-74 |
| Traer textos de la maqueta o de Android | `textos.mjs` | `function mockup(`, `function android(` | 35, 56 |

### Cómo agregar un texto

1. Mira si ya está: la clave de la maqueta es el nombre en `Tx` (`set_x` es `settings_x`). Con cantidad: `Tx.songs_n(3)`.
2. De la maqueta: `node windows/textos.mjs maqueta` escribe los que faltan. De Android: `node windows/textos.mjs android nombre`. Otro: una línea en `Tx.Windows.cs`, con los dos idiomas.
3. Nunca escrito en la pantalla. Los números y las fechas, con `Fmt`.

## Diagnóstico

| Qué | Archivo | Símbolo | Línea |
|---|---|---|---|
| El registro: escribir, códigos cortos y límite de tamaño | `Diagnostics/Log.cs` | `Log`, `Log.Error`, `CodeOf`, `Roll` | 20-166, 58-64, 89-100, 153-165 |
| Lo que se tapa (D-342) | `Diagnostics/Redactor.cs` | `Redactor.Clean` | 29-63 |
| Saber si la app se cerró sola, y por qué | `Diagnostics/Sessions.cs` | `Sessions.Begin`, `Sessions.Caught` | 29-61, 70-74 |
| La caída del motor: módulo, función y llamadas | `capi/Crash.cpp` | `crashed`, `address`, `nb_crash_file` | 68-96, 38-61, 100-106 |
| El ZIP del informe | `Diagnostics/DiagnosticReport.cs` | `DiagnosticReport.Save` | 31-51 |
| Qué lleva el informe, con la app abierta o sin abrirla | `Shell/Reports.cs` | `Reports.FullAsync`, `Reports.SaveWithoutApp` | 66-80, 15-36 |
| La página Diagnóstico | `Pages/DiagnosticsPage.cs` | `DiagnosticsPage` | 15-125 |

### Cómo anotar algo

- `Log.Info(Area.Scan, "…")`, `Log.Warn(Area.Network, "…", e)`. Un error: `var code = Log.Error(Area.Source, "…", e)`, y en pantalla el motivo en palabras simples con `Tx.error_code(code)`.
- El mismo problema da siempre el mismo código: se busca en `%LOCALAPPDATA%\Nimbeat\registros`.

## Antes de tocar

- Todo lo que va al registro pasa por `Redactor`. Si agregas una regla, agrega su caso en `RedactorTests.cs`.
- Ningún `catch` vacío: se anota, aunque la app lo resuelva sola.
- `CultureInfo.CurrentCulture` es la invariable en toda la app: un `ToString()` no cambia con el PC, y por eso **no** sirve para mostrar. Usa `Fmt`.
- Cambiar una regla de `Names.Key` pierde los Me gusta, las letras y las fotos ya guardadas.
- **Cómo comprobarlo:** `windows/revisar.sh`, con `RedactorTests.cs`, `DiagnosticsTests.cs`, `SettingsTests.cs` y `TextTests.cs`. El cifrado, el aviso de cierre y `--diagnostico` se prueban en GitHub (`windows/ci/recorrido.ps1`).
