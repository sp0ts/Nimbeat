# Cómo se construye Nimbeat para Windows

Las reglas comunes de la app final. Las lee **cada subagente antes de empezar** y cualquier sesión que retome el trabajo. El encargo es [`PROMPT-APP-FINAL.md`](PROMPT-APP-FINAL.md); el reparto y el avance, [`ESTADO.md`](ESTADO.md).

## Lectura mínima de cada paso

1. Este archivo y «Lo aprendido» en `ESTADO.md`.
2. [`../mapa/windows.md`](../mapa/windows.md): el índice de la app de Windows. De ahí, solo el archivo del mapa que toque.
3. El código de Android de la función, encontrado con [`../mapa/README.md`](../mapa/README.md). **Es la referencia de cómo se comporta.** Se lee el código de hoy, no los documentos viejos.
4. Las pantallas de la maqueta que cubre el paso (`docs/windows/maqueta/`) y sus equivalencias en [`WINUI.md`](maqueta/WINUI.md). **Es la referencia de cómo se ve.**

## Estructura

| Proyecto | Qué lleva | Reglas |
|---|---|---|
| `windows/Nimbeat.Core` | Todo lo que no es pantalla ni Windows: datos, ajustes, textos, registro, etiquetas, escaneo, fuentes, Tidal, playlists, letras, descargas, DLNA y las reglas del reproductor | `net10.0`, apto para AOT. Compila y se prueba en Linux. No usa WinUI ni la DLL del motor: recibe interfaces |
| `windows/Nimbeat` | `Nimbeat.exe`: pantallas (`Ui/`), puente con el motor (`Engine/`) e integración con Windows (`Shell/`) | WinUI 3 en C#, **sin XAML** (D-285). AOT |
| `windows/Nimbeat.Core.Tests` | Pruebas del núcleo | xUnit. Corren aquí con `dotnet test` y en GitHub |
| `engine/` | El motor, compartido con Android | Lo que se toque tiene que seguir pasando las pruebas de Android |

Carpetas y espacios de nombres del núcleo: `Diagnostics`, `Settings`, `Texts`, `Data`, `Tags`, `Scan`, `Library`, `Player`, `Sources` (con `Dropbox`, `Servers`, `Network`), `Tidal`, `Playlists`, `Lyrics`, `Downloads` y `Dlna`.

## Reglas

- **AOT:** nada de reflexión. JSON con `JsonDocument`/`JsonNode` o con generador de código; SQL escrito a mano sobre `Microsoft.Data.Sqlite`; sin contenedores de dependencias. Un aviso `IL2xxx` o `IL3xxx` propio es un error. Un paquete nuevo solo si es apto para AOT y su licencia es compatible; se anota en Licencias.
- **Nada espera en el hilo de la interfaz:** ni disco, ni red, ni base, ni motor. Todo `await` de la interfaz pasa por el contexto que anota los errores.
- **Ningún `catch` vacío.** Cada error va al registro con su área, su causa y su pila, también los que la app resuelve sola. En pantalla, palabras simples y un código corto que se puede buscar en el registro.
- **Nunca un secreto** en el registro, en el informe, en el repositorio ni en la salida de GitHub. Las contraseñas y los tokens se guardan solo en el almacén cifrado.
- **Textos:** siempre en español y en inglés, por su clave; nunca escritos en la pantalla. Se toman de la maqueta (`codigo/textos.js`) y, si faltan, de los `strings.xml` de Android.
- **Aspecto:** colores, medidas y textos se copian de la maqueta. Los colores son pinceles compartidos que cambian con el tema. Primero se usan las piezas comunes que ya existen en `Ui/`; una pieza que sirve a dos pantallas se hace común.
- **Un control que se ve, funciona.** Si su función llega en un paso posterior, el control **no se muestra todavía** y queda anotado en «Huecos entre pasos» de `ESTADO.md`, para que ese paso lo agregue. Nada de «próximamente», ni acciones vacías, ni datos inventados fuera de `--muestra`.
- **Una lista incompleta nunca borra.** Solo se quita lo que falta cuando la lista completa llegó sin errores.
- **Código:** simple, en el estilo del que ya está, con los nombres en inglés y los comentarios en español, pocos y solo cuando explican un porqué.
- **Pruebas:** no se quita ni se debilita ninguna. Se escriben pocas y donde un error cuesta caro (datos, borrados, señal, cola).

## Mapa: parte de cada cambio

El mapa de Windows funciona igual que el de Android: se abre **un solo archivo inicial**, [`../mapa/windows.md`](../mapa/windows.md), que dice «Si quieres cambiar… → ve a», y de ahí un archivo por área (`windows-*.md`) con tablas de qué, archivo, símbolo y línea, y al final «Antes de tocar». Quien agrega, mueve o quita código actualiza sus filas en el mismo commit y corre `python3 docs/mapa/lineas.py`; después, `--revisar` tiene que dar 0 errores y ningún aviso de archivo de `windows/` sin nombrar.

## Cómo se comprueba

1. `windows/revisar.sh`: compila todo el C# y corre las pruebas del núcleo.
2. Si se tocó el motor: `engine/windows.sh prueba`, `capi_tests.exe` en Wine y `engine/src/test/cpp/run.sh` (ver `ESTADO.md`).
3. GitHub: compila a nativo, abre la app, recorre las pantallas y guarda capturas. **Se bajan, se miran con los ojos** y se corrige lo que esté claramente roto: texto cortado, cosas encimadas, página vacía, colores ilegibles.

Las pantallas nuevas se agregan al recorrido automático. WinUI no corre en Linux ni en Wine: la app de verdad solo se ve en GitHub.

## Cómo se entrega un paso

- Commits chicos con el prefijo del paso (`P3: …`), siempre compilando, con `git push` seguido: si la sesión se corta, lo que no se subió se pierde.
- **GitHub solo cuando haga falta ver la app.** Un commit que se sube para no perder trabajo lleva `[skip ci]` en el mensaje; sin eso va el que necesita capturas o mediciones y, siempre, el que cierra el paso. El mapa va al día en cada uno.
- Rama `huemulmeister/magical-noether-64f566`. Sin ramas ni PR nuevos, sin reescribir la historia y sin fusionar. No se comenta en GitHub.
- Una duda menor se decide según la maqueta o Android y se registra en `DECISIONS.md` como **revisable**, con el siguiente número libre.
- Lo que solo puede probar el usuario (cuentas, servidores, su DAC) va a `PRUEBAS-FINAL.md`. Lo distinto de la maqueta o sin hacer, a «Diferencias y pendientes» de `ESTADO.md`, **sin adornos**.
- El paso se cierra con GitHub en verde, el mapa al día y su fila de `ESTADO.md` completada.
