# Pruebas de la dev40 · Calidades de descarga (D-148)

Instala `nimbeat-0.1.0-dev40.apk` encima de la dev39. La base de datos pasa a la versión 13 sola, sin volver a escanear. Lo que ya tenías descargado queda como **Máxima** (el original).

## Las tres calidades

| Calidad | Qué guarda | Cuánto ocupa (aprox.) |
|---|---|---|
| **Máxima** | El archivo original, sin tocar. | Lo que pese el original (un FLAC 24/96 de 4 min ≈ 120 MB). |
| **Intermedia** | FLAC 16 bits a 44,1 o 48 kHz (88,2 y 176,4 bajan a 44,1; 96 y 192 a 48), con dither. | ≈ 25 MB por canción de 4 min. |
| **Bajo espacio** | Opus 160 kbps a 48 kHz. | ≈ 5 MB por canción de 4 min. |

Reglas:

- Lo que ya viene con pérdida (MP3, AAC, Opus) nunca se vuelve a comprimir.
- Un FLAC que ya es calidad CD (16 bits, hasta 48 kHz) queda igual en Intermedia.
- DSD pasa a FLAC 24/88,2 en Intermedia y a Opus en Bajo espacio.
- MQA queda original salvo en Bajo espacio.

La conversión la hace el teléfono después de bajar el archivo. Una canción tarda unos segundos.

## 1. Ajustes › Descargas y caché

1. Abre **Ajustes › Descargas y caché**. Arriba está **Calidad de las descargas** con Máxima · Intermedia · Bajo espacio.
2. Elige una. La nota de abajo explica qué hace.
3. En **Sin conexión**, si tienes descargas en más de una calidad, se ve cuánto hay de cada una.
4. Si eliges una calidad distinta de lo que ya está descargado, aparece **Convertir lo descargado a …**. Tócalo y confirma.
   - Para **bajar** de calidad (por ejemplo de Máxima a Bajo espacio) convierte desde el archivo que ya está en el teléfono, sin volver a bajarlo.
   - Para **subir** a Máxima hay que bajar el original otra vez.
   - Mientras tanto sigue sonando lo que hay.

## 2. Descargar un álbum

1. Abre un álbum de Dropbox (o de un servidor o carpeta de red) y toca **Descargar**.
2. Debe abrirse **Descargar el álbum** con las tres calidades y el tamaño aproximado de cada una (≈ X MB o GB).
3. Debajo dice cuántas canciones hay por bajar y cuántas ya están en el teléfono.
4. Si algunas ya están descargadas en otra calidad, aparece la casilla **Pasar también las descargadas a …**.
5. Elige **Bajo espacio** y toca **Descargar**. Espera a que termine.
6. Mantén presionada una canción del álbum (Información). En **Sin conexión** debe decir **"Descargada · Bajo espacio · Opus 160"**.
7. Activa el modo avión y reprodúcela.
   - En **Reproduciendo**, el origen dice **"Descargada de Dropbox · … · Bajo espacio"**.
   - La línea de la ruta de señal muestra **OPUS**.
   - En la cola, la fila dice **"Descargada · Opus 160"**.
8. Repite con **Intermedia** en un álbum Hi-Res (24/96 o 24/192). La información debe decir **"Intermedia · FLAC 16/48"** (o **16/44,1** para 88,2 y 176,4).

## 3. Playlists

1. Abre una playlist con canciones de la nube.
2. En la tarjeta, bajo **Suena: …**, hay una línea nueva: **"Sin descargar"** o **"Descargadas N de M"**, la calidad, y los botones **Quitar** y **Descargar**.
3. Toca **Descargar** y elige una calidad. Esa calidad queda guardada para la playlist: la línea la muestra en negrita, en vez de **"· por defecto"**.
4. **Quitar** borra las descargas de esa playlist.

## 4. Tidal

Con la sesión de Tidal abierta:

1. Abre un álbum de Tidal que esté en tu biblioteca y toca **Descargar**. Ahora Tidal también aparece.
2. Las de Tidal bajan **de a una**: en Ajustes › Descargas y caché se ve la que va y cuántas faltan.
3. Calidades en Tidal:
   - **Máxima** pide Hi-Res (si el álbum lo tiene).
   - **Intermedia** pide FLAC 16/44,1, sin convertir.
   - **Bajo espacio** baja FLAC 16/44,1 y lo pasa a Opus.
4. Con el modo avión debe sonar. El origen dice **"Descargada de Tidal"**. La información dice **"Descargada · Máxima · FLAC 24/96"** o lo que corresponda.
5. Cierra sesión de Tidal (Ajustes › Fuentes › Tidal). Las descargas de Tidal se borran (el espacio usado baja).
6. No hace falta probarlo, pero queda así: cada 30 días se pregunta a Tidal si las canciones descargadas siguen disponibles, y las que ya no estén se borran.

## 5. Máxima calidad en la cola con algo reducido

1. Descarga un álbum Hi-Res en **Bajo espacio**.
2. Con conexión, ponlo con **mantener presionado Reproducir › Reproducir en máxima calidad**. Debe sonar el original de la nube (el origen no dice "Descargada").
3. Con el modo avión debe sonar la descarga en Opus.

## Qué mandar si algo falla

El informe de Diagnóstico (incluye las líneas de Tidal "Descarga …") y qué calidad elegiste. Si una conversión falla, el aviso de Ajustes › Descargas y caché dice **"No se pudieron descargar N: No se pudo convertir: …"**.
