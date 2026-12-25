# Windows: estado del trabajo

Lo lleva el coordinador. Si la sesión se corta, otra sigue desde aquí. El plan está en [`PLAN-COMPLETO.md`](PLAN-COMPLETO.md).

## Ahora

| Fase | Ronda | Estado |
|---|---|---|
| W1 · Maqueta final | 1 | [Revisión 1](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8051719684) y [Corrección 1](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8054354724) hechas: 28 de 28 corregidos (`677413f`). A pedido del usuario hay una **variante de escritorio** para comparar, con el botón «Diseño: Actual, Escritorio» (`codigo/escritorio.js`, `estilos/escritorio.css`). **Espera que el usuario elija**; después, la que no quede se quita y sigue la revisión 2. [Borrador](https://claude.ai/artifact/XcvVso8JakHa4AL17SegD8) del 24 de diciembre, sin las correcciones |

## Pendiente del usuario

| Qué | Detalle |
|---|---|
| **Firma digital** | El Control inteligente de aplicaciones bloqueó Nimbeat Lab en su PC (2026-12-24), lo que indica Windows 11. No admite excepciones por app y un certificado autofirmado no sirve. Hace falta para la W12. Opciones: Microsoft Store (MSIX), SignPath Foundation (hay que confirmar si acepta los binarios de WinUI) o un certificado OV de pago. Confirmó que hay que resolverlo sí o sí. **La elige el usuario** |
| Detalles de la W0 | El 2026-12-24 el usuario informó: Nimbeat Lab suena bien por el Q11 en exclusivo y en compartido. DSD sin probar. Para abrirla **desactivó** el Control inteligente de aplicaciones |
| **Rumbo del aspecto** | De Nimbeat Lab dijo: «se parece, pero siento que es muy aplicación de Android portada; buscaría algo más completo, tipo aplicación de Windows de escritorio». La maqueta tiene que responder a eso, y él la juzga |

## Fases cerradas

| Fase | Commit | Comentario de cierre |
|---|---|---|
| W0 · Prueba técnica | `c5a591c` | Programada y verde en GitHub. El usuario la probó en su PC: suena bien por el Q11 en exclusivo y compartido. DSD sin probar |

## Herramientas para trabajar desde Linux

| Qué | Cómo |
|---|---|
| Instalar | `apt-get install -y dotnet-sdk-10.0 g++-mingw-w64-x86-64-posix nasm wine64 wine ffmpeg` |
| Ver si el C# compila | `windows/revisar.sh`, en segundos |
| Compilar el motor para Windows | Una vez `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`; después `engine/windows.sh prueba` |
| Probar la DLL en Wine | `mkdir -p /run/user/0` (sin esa carpeta Wine se cae) y, en `engine/out/windows-x64`, `LC_ALL=C.UTF-8 XDG_RUNTIME_DIR=/run/user/0 WINEDEBUG=-all wine capi_tests.exe prueba` |
| Pruebas del motor en Linux | `engine/src/test/cpp/run.sh`, con FFmpeg y soxr `host` |
| La app de verdad | Solo en GitHub: compila, mide y captura. Artefactos `nimbeat-lab-windows` y `capturas-windows` |

## Lo aprendido en la W0

- **Wine perdona errores de memoria que Windows no:** una DLL que pasa en Wine igual tiene que pasar en GitHub.
- **Nada de `thread_local` con destructor en el motor:** MinGW los destruye mal al cerrar el hilo.
- **No reemplazar los recursos de un botón que ya está en pantalla:** WinUI cierra la app. Se usan pinceles propios que cambian de color.
- **`EnableMsixTooling` tiene que seguir en el proyecto:** sin él, al publicar faltan los estilos de WinUI.
- **Una excepción después de un `await` cierra la app sin explicación:** queda en `%TEMP%\nimbeat-lab-error.txt` gracias a `UiContext`.
- **El audio virtual de GitHub no llega a 176,4 kHz**, no hay tarjeta gráfica y el vidrio sale sin desenfoque: DoP, fluidez y desenfoque se comprueban en el PC del usuario.
- **COM no se apaga mientras vive la app:** al soltarlo, Windows podía estar avisando de un DAC que se conectaba o se iba, y la app se cerraba con `0xC0000005` (corregido en `4dea591`). Se veía en 1 de cada 40 compilaciones; `windows/ci/repetir-motor.ps1 … -Desconectar` lo repite en minutos.
