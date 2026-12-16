# Pruebas de la dev39 · Qué copia suena (D-147)

Instala `nimbeat-0.1.0-dev39.apk` encima de la dev38. La base de datos pasa a la versión 12 sola, sin volver a escanear.

Para estas pruebas sirve tener canciones que estén en **dos o más fuentes** (por ejemplo en el teléfono y en Dropbox, o en Dropbox y en Tidal).

**El orden en que mandan las reglas:** copia fijada en la playlist › modo de la cola › regla de la playlist › Ajustes.

## 1. Respaldo si una copia falla

1. Pon una canción que esté en Dropbox y en otra fuente (Tidal, el teléfono o un servidor), en una cola que la toque desde Dropbox.
2. Corta el acceso a Dropbox: por ejemplo, desconéctalo en Ajustes › Fuentes. Otra forma es usar una canción de un servidor que tengas apagado.
3. Toca la canción: debe sonar desde la otra copia y aparecer el aviso **"Sonó desde X: Y no respondió"**.
4. En el informe (Diagnóstico) queda una línea **"Copia de respaldo"**.

## 2. Modo de calidad de la cola

En **Reproduciendo › Cola** hay un chip **Calidad · Según ajustes ▾**. Tócalo:

| Modo | Qué hace |
|---|---|
| Según ajustes | Como siempre (Ajustes › Biblioteca). |
| Lo que tengo en el teléfono | Lo propio y descargado primero. |
| Máxima calidad | La copia de más calidad; Tidal en Hi-Res aunque estés con datos móviles. |
| Ahorrar datos | Lo del teléfono; si no hay, lo que gaste menos (Tidal en AAC 320). |
| Solo en el teléfono | Lo que no está en el teléfono se ve apagado y se salta. |
| Orden propio | Ordenas las fuentes con ↑ ↓. |

1. Elige **Máxima calidad** con **Aplicar también a la que suena** marcado. La canción que suena debe cambiar a la copia de más calidad **en el mismo segundo**.
2. Prueba **Solo en el teléfono**. Junto al chip debe decir **"N se salta(n)"**, esas filas se ven apagadas y Siguiente las salta.
3. El modo vale solo para esa cola. Si pones otro álbum, vuelve a **Según ajustes**.
4. **Elegir otra copia para una canción:** cada fila de la cola muestra su copia (por ejemplo "Dropbox · FLAC 16/44,1 ▾"). Tócala y elige otra en **¿Qué copia suena?**. Vale solo para esta vez.

**Desde un álbum o una playlist:** mantén presionado **Reproducir**. Debe ofrecer:

- Reproducir en máxima calidad
- Reproducir ahorrando datos
- Reproducir lo del teléfono primero
- Reproducir solo lo del teléfono

## 3. Regla de una playlist

1. Abre una playlist. En la tarjeta de arriba dice **"Suena: Según ajustes"**. Toca **Cambiar**.
2. Elige entre **Como en Ajustes**, **Lo que tengo en el teléfono**, **Mejor calidad** o **Una fuente primero** (tocas la fuente que va primero).
3. La tarjeta debe decir la regla, por ejemplo **"Suena: Primero Dropbox"**, y las píldoras de cada canción deben marcar la copia que va a sonar.
4. Cierra y vuelve a abrir la app: la regla se mantiene.

## 4. Fijar la copia de una canción en una playlist

1. En una playlist, busca una canción que tenga **dos o más copias** y toca su píldora de copia (por ejemplo "Dropbox").
2. Elige **Usar esta en esta playlist**. Aparece un **candado** en la píldora.
3. Reproduce la playlist: esa canción suena desde la copia fijada, aunque la regla de la playlist diga otra cosa.
4. Para quitarla: píldora › **Volver a la regla de la playlist**.

## 5. Sin conexión

1. Activa el modo avión.
2. Abre una playlist. Debe decir **"Sin conexión: N de M suenan desde el teléfono"**, y las canciones sin copia en el teléfono se ven apagadas.
3. Reproduce: solo suenan las que están en el teléfono, propias o descargadas; las demás se saltan.
4. Quita el modo avión: todo vuelve a la normalidad, incluido Tidal.

## 6. Calidad del catálogo de Tidal

1. En **Buscar** (sección Tidal) y en las páginas de un álbum o artista de Tidal hay un chip **Tidal · Según la red ▾**.
2. Elige **Calidad CD (16/44,1)** o **AAC 320** y reproduce algo del catálogo. En la ruta de señal y en el informe (sección Tidal: "pedida …, entregada …") debe verse la calidad elegida.
3. **Según la red** vuelve a lo de Ajustes › Tidal (wifi / datos).

## 7. Lo de antes sigue igual

Se mantienen sin cambios:

- La letra al centro.
- Descargar e información en todas las listas.
- MQA en segundo plano.
- Reproducción por el Q11, el Quad DAC y Bluetooth.

**Siguiente (dev40, D-148):** calidades de descarga (Máxima, Intermedia, Bajo espacio), convertir lo descargado y descargas de Tidal de a una.
