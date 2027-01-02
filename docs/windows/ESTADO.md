# Windows: estado del trabajo

Lo lleva el coordinador. Si la sesión se corta, otra sigue desde aquí. El plan está en [`PLAN-COMPLETO.md`](PLAN-COMPLETO.md).

## Ahora

App final en modo directo (D-351), un subagente nuevo por paso y de a uno. **Para retomar:** lee [`COMO-SE-CONSTRUYE.md`](COMO-SE-CONSTRUYE.md), mira `git log` y el resultado de GitHub, y sigue con el primer paso que no diga «Cerrado». Si dice «En curso», su avance está en los commits con su prefijo y en la columna de la derecha.

| Paso | Qué | Fases | Estado | Avance |
|---|---|---|---|---|
| P0 | Maqueta: Biblioteca en Mi música y Streaming (D-352) | W1 | Cerrado | `62b454c`. Página `#streaming` con sus estados, buscador por partes y detalles en D-353. Prueba de la maqueta completa, sin problemas |
| P1 | Base: núcleo, app, base de datos, ajustes, credenciales, idiomas, diagnóstico, mapa y GitHub | W2 | Cerrado | `d330d28`. Nimbeat.exe con su núcleo, base, ajustes, credenciales, dos idiomas, diagnóstico completo, biblioteca de muestra, recorrido automático e instalador. Las pantallas siguen siendo las de la prueba técnica, más Diagnóstico. Decisiones D-354 y D-355. Qué usar: [mapa de Windows](../mapa/windows.md) |
| P2 | Marco, navegación y piezas comunes | W8 | Cerrado | `386242f` a `8a90916` y el de cierre. Marco, navegación, piezas, acciones, atajos y las pantallas Canciones, Álbumes, Álbum, Playlist, Me gusta, Diagnóstico y Reproduciendo; el recorrido de GitHub pasa sin errores en tres tamaños, dos temas y dos idiomas. Decisión D-356 |
| P3 | Motor al día y reproductor | W3 | Cerrado | `84aa26d` a `3e69193` y el de cierre. El motor negocia frecuencia y bits juntos, avisa de dispositivos y no espera a un DAC colgado. El reproductor definitivo (`MusicPlayer`) reemplaza al de la prueba técnica: cola, aleatorio, repetir, retomar, salidas con su perfil, volumen, ecualizador, AutoEQ, ReplayGain, ruta con datos del motor e historial. En GitHub suena de verdad en exclusivo y compartido, sin cortes. Las pantallas de salidas, ecualizador y calidad de la cola son de P4. Decisión D-357. Cómo usarlo: [mapa](../mapa/windows-reproductor.md) |
| P4 | Reproduciendo, cola, ruta, salidas, ecualizador y perfiles | W9 | Cerrado | `9f81224` a `7296739` y el de cierre. Panel de Sonido, salidas y la página de cada una, ecualizador gráfico y paramétrico con presets y archivos, AutoEQ, ruta con sus niveles, «Hacerlo bit-perfect», calidad de la cola y copia fijada en una playlist; y Ajustes con Reproducción, Sonido y salidas, Apariencia y Avanzado. El recorrido comprueba, con equipos simulados, que cada control cambie lo que informa el reproductor. Decisión D-358. Mapa: [Sonido](../mapa/windows-sonido.md) |
| P5 | Biblioteca del PC por dentro: etiquetas, escaneo, copias | W4 | En curso | Empezado: lector de etiquetas |
| P6 | Inicio, Biblioteca, álbum, artista, carpetas, Buscar, historial, menús y selección | W8 | Por empezar | |
| P7 | Dropbox, lectura por partes y caché; Navidrome, Jellyfin y Plex | W5a, W5b | Por empezar | |
| P8 | SMB, SFTP, FTP y WebDAV; pantallas de Fuentes | W5c, W10 | Por empezar | |
| P9 | Tidal: por dentro y sus pantallas | W6, W10 | Por empezar | |
| P10 | Playlists, importar y letras, con sus pantallas | W7, W10 | Por empezar | |
| P11 | Copias, descargas, imágenes de artistas y análisis de MQA, con sus pantallas | W7, W10 | Por empezar | |
| P12 | Ajustes completos, buscador de ajustes y asistente | W10 | Por empezar | |
| P13 | Integración con Windows y DLNA | W11 | Por empezar | |
| P14 | Versión final: instalador, aviso de versión nueva, licencias, repaso de cada botón y guía de pruebas | W12 | Por empezar | |

### Huecos entre pasos

Lo que un paso dejó sin mostrar porque su función llega después. Quien lo resuelve borra la fila.

| Control o función | Falta | Lo resuelve |
|---|---|---|
| **Acciones sin definir en `Acts`** (no se ven hasta asignarlas; ya tienen su lugar en menús, barras, atajos y lista de atajos) | `ChooseCopy`, `Info` y `AlbumInfo` | P6 |
| | `Import` · `Download` y `RemoveDownload` · `Setup` | P10 · P11 · P12 |
| **Pantallas que el marco ya nombra y no existen** (`Pages.Has`): inicio, historial, artistas, artista, carpetas, buscar · streaming, catalogo · playlists · descargas · tu, las secciones de Ajustes que faltan | Registrarlas con su nombre de la maqueta: su entrada del menú, su atajo y sus enlaces aparecen solos | Cada paso |
| **Fuentes** solo ofrece la carpeta de este PC | El `Connect` de cada tipo en `SourceLook.Types`, su clase en `app.Sources.Kinds` y lo propio de su página en `SourcePage.Options`: acceso, dirección, Probar, huella, y lo de Tidal. [Cómo](../mapa/windows-biblioteca-datos.md#cómo-agregar-un-tipo-de-fuente) | P7, P8 y P9 |
| La playlist que se importó no se empareja otra vez al llegar música nueva | `app.Sources.Settled` avisa cuando todo terminó de leerse. Android llama ahí a `rematch` | P10 |
| Las fotos de artistas no se buscan al llegar música nueva | El mismo `Settled` | P11 |
| Las copias descargadas de una fuente que se quita | `OfflineRepo` ya pierde su fila; falta borrar el archivo | P11 |
| La imagen elegida para una playlist | No va en `AppPaths.Art`: ahí se borra lo que no es portada de un álbum | P10 |
| «Elegir la copia» en la cola y en los menús | `CopyChooser.AllAsync` da las copias en orden y `MusicPlayer.UseCopy` usa una. `CopyDialogs` ya tiene la cabecera y las filas | P6 |
| La regla de copias de una playlist no se puede cambiar (ya se respeta al reproducirla, igual que las fijadas) | `CopyDialogs.Rules` es el mismo cuadro de la cola; se guarda con `Playlists.SetCopyRule` | P10 |
| Las fuentes de la nube, los servidores y Tidal no suenan: dicen que todavía no se puede | Poner su `ICopyOpener` en `hub.Player.Loader.Openers` ([cómo](../mapa/windows-reproductor.md#cómo-agregar-una-fuente-que-suena)). «Preferir Tidal»: `TidalFirst`, en `Playback` | P7, P8 y P9 |
| Una llamada no pausa: nadie avisa al reproductor | `MusicPlayer.CallStarted` y `CallEnded` ya hacen lo que dice el ajuste; falta escuchar a Windows (`IAudioVolumeDuckNotification`) | P13 |
| Al silenciar o bloquear Windows, o con las teclas multimedia, no pasa nada todavía | `MusicPlayer.Pause`, `Resume`, `Next`… | P13 |
| «Nada sonando» no muestra lo escuchado hace poco; sí las formas de empezar | El historial, a la derecha | P6 |
| Un álbum no muestra de dónde suena, sus copias, «Más de…», Descargar ni la flecha de Reproducir (`Controls.Split` ya está) | `AlbumPage` | P6 |
| El buscador no tiene los botones de dónde buscar ni separa Mi música de Streaming | `Finder.DrawAsync` | P6 |
| Una playlist no muestra su barra de calidades, sus columnas de fuentes fijadas, las que faltan ni Editar | `PlaylistPage` | P10 |
| El panel Sonando y Reproduciendo no tienen la pestaña Letra | Una línea en `NowPanel.Tabs` y otra en `NowViews.Tabs` | P10 |
| Ajustes no tiene buscador, perfil ni las secciones General, Biblioteca, Almacenamiento, Letras, Windows y Acerca de | El marco está en `SettingsPage`: una sección aparece al registrar su pantalla. En Avanzado falta plegar según el perfil | P12, y cada paso las suyas |
| «Durante una llamada» no está en Ajustes › Reproducción | `PlaybackSettingsPage`, cuando alguien avise de las llamadas | P13 |
| «Mostrar Nimbeat al conectar un DAC USB» no está en Sonido y salidas | `OutputsPage`, con `AppSettings.OpenOnDac` | P13 |
| Los equipos de la red no están entre las salidas, ni sus niveles en «¿Qué significan los niveles?» | `OutputsPage`, `OutputPage`, `SoundPanel` y `PathList.Meanings` | P13 |
| Mientras llega una canción de la nube no se ve cuánto falta, ni se dice que suena otra copia | `NowSummary`: `buffering` y el aviso `np_other_copy` de la maqueta | P7 |
| Los ajustes de la ventana y de las listas, Tema, Idioma, color de la portada y de reposo ya funcionan; los demás solo se guardan | Cada paso conecta los suyos: se leen de `AppSettings`, no se crean otros | Todos |
| `--seguro` no lee ni vigila ninguna fuente, pero todavía no impide que una se conecte por su cuenta | Mirar `Services.Safe` antes de conectar | P7, P8 y P9 |
| `Sessions.Doing` («Hacía: …» en el informe de un cierre) dice si sonaba y si leía una fuente | Llamarlo también al descargar, con su propio nombre de parte | P11 |
| Las claves de Tidal llegan a `BuildInfo.Tidal…`, y nadie las usa | Pasarlas al núcleo; vacías, Tidal desactivado | P9 |
| Las filas `offline` de la muestra apuntan a archivos que no existen | Que la limpieza de descargas no las borre con `--muestra`, o que se creen | P11 |
| Al cerrar sesión o apagar Windows con la app abierta puede no alcanzar a borrarse la marca de sesión | Apagar ya se distingue por la hora de encendido. Falta atender `WM_ENDSESSION` para cerrar sesión y el apagado con inicio rápido | P13 |

### Diferencias y pendientes

Lo que quedó distinto de la maqueta, sin hacer o sin probar.

| Qué | Por qué | Paso |
|---|---|---|
| «Guardar» en Diagnóstico deja un ZIP en Documentos | La maqueta habla solo de «Informe»: el encargo pide el ZIP con registros y ajustes | P1 |
| Desenfoque de menús, paneles y encabezado pegado; puntero al ajustar columnas; arrastrar con el mouse; lector de pantalla; escala de 125 % o más y «Tamaño del texto» | Programados, pero GitHub no permite verlos: no tiene tarjeta gráfica ni mouse. Se comprueban en el PC del usuario | P2 |
| La sombra de una portada y el texto quedan hasta 2 px más abajo que en la maqueta | WinUI calcula distinto la línea de texto | P2 |
| Las portadas de la muestra son dibujos más simples que los de la maqueta | Son imágenes creadas al llenar la muestra | P1 |
| Con un volumen que no se puede bajar (DSD por DoP, o «Solo el DAC» sin volumen propio) y la barra bajo el 100 %, un diálogo pregunta antes de sonar | La maqueta solo lo muestra fijo; lo pide D-340 | P3 |
| La ruta dice «En el DAC, al 40 %», «En silencio» o «A 16 bits» cuando pasa | La maqueta no tiene esos casos | P3 |
| Sin probar en un equipo real: DoP, volumen del DAC por hardware, seguir a Windows al cambiar de salida, desconectar el DAC con la app sonando, y que un DAC colgado no trabe nada | GitHub solo tiene un dispositivo virtual sin volumen propio. Las reglas sí están probadas, con un motor de mentira | P3 |
| Las salidas HDMI y ópticas tienen su propio tipo | La maqueta no las nombra: irían con los altavoces | P3 |
| La maqueta no tiene «La de Windows», «Reducir bits si el DAC no llega», «Exportar a un archivo», «Cambiar nombre» de un preset ni «Guardar como playlist» | Son funciones de Android o del encargo; van con las mismas piezas (D-358) | P4 |
| El ecualizador de una salida que no suena se abre sin pasar a ella | La maqueta cambiaba de salida al abrirlo; cambiar de equipo solo por mirar sorprende | P4 |
| AutoEQ no muestra nada hasta escribir dos letras | La maqueta lista 11 modelos; la base real tiene casi 9.000 | P4 |
| El botón de la salida dice el nombre completo del equipo («FiiO Q11» y no «Q11») | Windows no da un nombre corto | P4 |
| Sin probar en un equipo real: lo que acepta un DAC, su volumen propio, los cambios de modo con música y las ventanas para elegir y guardar archivos | El recorrido usa equipos simulados y prueba importar y exportar sin esas ventanas | P4 |
| Búfer sale como «–» cuando no suena nada | La maqueta muestra siempre 98 %: aquí es el dato real del motor | P1 |
| Sin comprobar en un PC real: el aviso tras una caída nativa de un driver, y lo que se lee del informe de errores de Windows | En Wine y en las pruebas sí; en GitHub solo se prueba el cierre a la fuerza | P1 |

| «Agregar una fuente» abre directo la elección de carpeta | La maqueta muestra antes los diez tipos; esa ventana ya está y aparece sola cuando haya dos o más | P5 |
| La elección de carpeta tiene una flecha para entrar en cada una y «Elegir otra carpeta…», que abre la de Windows | La maqueta solo permite subir | P5 |
| La página de una fuente dice «Dejar de leer» mientras se lee | La maqueta no tiene cómo cancelar | P5 |
| Las canciones de un disco que no está siguen a la vista como si sonaran; al tocarlas, suena otra copia o se avisa | Android hace lo mismo con la memoria externa | P5 |
| Los `.mka` entran con los datos de su ruta, sin duración | Android tampoco lee sus etiquetas | P5 |
| Sin probar en un equipo real: un disco USB que se expulsa, OneDrive sin descargar, un disco que gira y una unidad de red | En GitHub solo hay un disco interno. Las reglas están probadas con una fuente de mentira | P5 |

## Pendiente del usuario

| Qué | Detalle |
|---|---|
| **Firma digital** | El Control inteligente de aplicaciones bloqueó Nimbeat Lab en su PC (2026-12-24), lo que indica Windows 11. No admite excepciones por app y un certificado autofirmado no sirve. Hace falta para la W12. Opciones: Microsoft Store (MSIX), SignPath Foundation (hay que confirmar si acepta los binarios de WinUI) o un certificado OV de pago. Confirmó que hay que resolverlo sí o sí. **La elige el usuario** |
| Detalles de la W0 | El 2026-12-24 el usuario informó: Nimbeat Lab suena bien por el Q11 en exclusivo y en compartido. DSD sin probar. Para abrirla **desactivó** el Control inteligente de aplicaciones |

## Fases cerradas

| Fase | Commit | Comentario de cierre |
|---|---|---|
| W1 · Maqueta final | `9cfde6d` | **Aprobada por el usuario el 2026-12-30** (D-351). [Revisión 2](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8057883145) y [Corrección 2](https://github.com/sp0ts/Nimbeat/pull/12#issuecomment-8062380957). Capturas en `maqueta/referencia/`. Menor pendiente para la app: al soltar una canción en una playlist de solo lectura, decir por qué no entra |
| W0 · Prueba técnica | `c5a591c` | Programada y verde en GitHub. El usuario la probó en su PC: suena bien por el Q11 en exclusivo y compartido. DSD sin probar |

## Herramientas para trabajar desde Linux

| Qué | Cómo |
|---|---|
| Instalar | `apt-get install -y dotnet-sdk-10.0 g++-mingw-w64-x86-64-posix nasm wine64 wine ffmpeg` |
| Ver si el C# compila y pasan las pruebas del núcleo | `windows/revisar.sh`, en segundos. `--sin-pruebas` solo compila; `windows/revisar.sh DatabaseTests` corre unas |
| Ahorrar compilaciones de GitHub en commits intermedios | `[skip ci]` en el mensaje. El último commit del paso va sin eso |
| Traer un texto de Android o de la maqueta | `node windows/textos.mjs` |
| Compilar el motor para Windows | Una vez `engine/ffmpeg/build.sh windows` y `engine/soxr/build.sh windows`; después `engine/windows.sh prueba` |
| Probar la DLL en Wine | `mkdir -p /run/user/0` (sin esa carpeta Wine se cae) y, en `engine/out/windows-x64`, `LC_ALL=C.UTF-8 XDG_RUNTIME_DIR=/run/user/0 WINEDEBUG=-all wine capi_tests.exe prueba` |
| Pruebas del motor en Linux | `engine/src/test/cpp/run.sh`, con FFmpeg y soxr `host` |
| La app de verdad | Solo en GitHub: compila, recorre, mide y captura. Artefactos `INSTALADOR-Nimbeat-Windows` y `capturas-windows` ([cómo bajarlos](../mapa/windows-pruebas.md#github)) |

## Lo aprendido

- **Wine perdona errores de memoria que Windows no:** una DLL que pasa en Wine igual tiene que pasar en GitHub.
- **Nada de `thread_local` con destructor en el motor:** MinGW los destruye mal al cerrar el hilo.
- **No reemplazar los recursos de un botón que ya está en pantalla:** WinUI cierra la app. Se usan pinceles propios que cambian de color.
- **`EnableMsixTooling` tiene que seguir en el proyecto:** sin él, al publicar faltan los estilos de WinUI.
- **Una excepción después de un `await` cierra la app sin explicación:** `UiContext` la guarda antes, y al volver a abrir la app lo dice.
- **El audio virtual de GitHub no llega a 176,4 kHz**, no hay tarjeta gráfica y el vidrio sale sin desenfoque: DoP, fluidez y desenfoque se comprueban en el PC del usuario.
- **COM no se apaga mientras vive la app:** al soltarlo, Windows podía estar avisando de un DAC que se conectaba o se iba, y la app se cerraba con `0xC0000005` (corregido en `4dea591`). Se veía en 1 de cada 40 compilaciones; `windows/ci/repetir-motor.ps1 … -Desconectar` lo repite en minutos.
- **El motor de `main` (D-288 a D-298) ya está unido** y conserva `ByteSource`. Una lectura que falla devuelve −errno: así el motor sabe si repetirla. Lo que la app de Windows todavía no usa está en la tabla de `PROMPT-APP-FINAL.md`.
- **Las claves `set_…` de la maqueta son `settings_…` en `Tx`:** C# reserva `set_x` para la propiedad `x`.
- **Con `InvariantGlobalization` activado, .NET no separa la letra de su tilde** y «canción» no encuentra «cancion». Por eso está apagado, y la cultura de la app es la invariable: lo que se muestra pasa por `Fmt`.
- **Los nombres de espacios tapan a los de clases:** no llames `Player`, `Settings`, `Library` o `Data` a una clase, porque ya son espacios de nombres.
- **Un `MaxWidth` en el contenido de un `ScrollViewer` lo corre a la derecha y lo corta.** El ancho de lectura se limita con `MaxWidth` en la columna de un `Grid` (ver `DiagnosticsPage`).
- **A la ventana solo se le pregunta desde su hilo**, también su `Handle`: se pide antes de pasar a un `Task.Run`.
- **El registro se escribe siempre en español**, aunque la app esté en inglés: lo lee quien la arregla.
- **Un `Setter` no acepta null, `IsEnabledChanged` no avisa antes de que el control esté en pantalla, y `ResizeClient` suma una barra de título** aunque la ventana dibuje la suya.
- **WinUI le da el foco a lo primero que encuentra cuando desaparece lo que lo tenía:** nada debe abrirse solo por recibirlo.
- **Un menú abierto en una posición (`ShowAt` con un punto) queda en una ventana aparte:** no sale en las capturas y su acrílico no tiene qué desenfocar. `Menus.ShowAt` lo abre junto a un elemento de 1 px puesto en ese punto.
- **Los menús y paneles van con `ShouldConstrainToRootBounds`:** así el acrílico deja ver la app y salen en las capturas.
- **Un `Initialize` que falla puede ser solo por ese envase:** la salida prueba los más anchos, nunca uno con menos bits. Lo que acepta un DAC se pregunta una vez y se recuerda hasta que Windows avise de un cambio.
- **El volumen de un DAC en exclusivo es el mismo de Windows:** si Nimbeat lo deja en su valor, las demás apps quedan en silencio o a todo volumen. Por eso vuelve a como estaba.
- **Scream no tiene volumen de hardware ni llega a 176,4 kHz:** ese volumen y el DoP solo se comprueban con un DAC de verdad.
- **Una aserción dentro de algo que corre el reproductor no hace fallar la prueba:** él atrapa la excepción y la anota. Se guarda en una variable y se revisa después (`RandomOrdersNeverBreakTheRules`).
- **Los avisos que se muestran llevan el nombre de la canción; el registro no.** `Fail` recibe aparte lo que se anota.
- **`Window.Close` no avisa antes de cerrar:** todo lo que cierra la app pasa por `MainWindow.Leave`, que suelta el DAC y guarda la cola.
- **`ItemsRepeater` no redibuja solo al cambiarle los datos** si el diseño es propio: devuelve las filas que ya tenía, con lo anterior. Un diseño nuevo hereda de `FreshLayout`, que las suelta.
- **Con un menú abierto no se redibuja su botón:** al cerrarse, WinUI le devuelve el foco y, si ya no está, lo manda a cualquier parte. `Live` espera a que se cierre.
- **Un `Btn` que hace algo con `Click` no responde al lector de pantalla ni a `Press`:** se agrega con `Then`.
- **En el recorrido hay dos colas y dos rutas a la vez** (la del panel Sonando sigue ahí, invisible, detrás de Reproduciendo): se busca dentro de `PlayingView`.
- **Las filas de vidrio no se ven dentro de un diálogo:** su grupo pasa por `Rows.InDialog`.
