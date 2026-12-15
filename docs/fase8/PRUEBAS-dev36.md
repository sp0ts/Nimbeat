# Pruebas de la dev36 · MQA y Hi-Res dudoso, descargas en segundo plano y widgets

Instala `nimbeat-0.1.0-dev36.apk` encima de la dev35. La base de datos pasa sola a la versión 10 (agrega la tabla del análisis): tu biblioteca, playlists y ajustes se conservan.

## 1. MQA y Hi-Res dudoso (D-140)

Mientras suena una canción sin pérdida, Nimbeat mira sus **primeros 30 segundos con sonido** y busca cuatro cosas. No cambia el audio ni hace una pasada aparte; el resultado queda guardado.

| Lo que busca | Cómo se ve |
|---|---|
| Firma **MQA** escondida en los bits de abajo | Insignia turquesa **MQA** (o **MQA STUDIO**) y, en la ruta de señal, la frecuencia original |
| Dice más de 48 kHz, pero no tiene nada sobre ~24 kHz (un 44,1 o 48 inflado) | Insignia ámbar **DUDOSO** |
| Corte bajo 19,5 kHz, como el de un MP3 o AAC | Insignia **DUDOSO** |
| Dice 24 bit, pero los 8 bits de abajo siempre están en cero (un 16 bit rellenado) | Insignia **DUDOSO** |

**Pasos:**
1. Pon una canción Hi-Res que sepas que es buena (24/96 o 24/192 de un master real) y déjala sonar unos 30 segundos.
2. Abre **Reproduciendo › ruta de señal**: aparece la etapa **Análisis** con "Sin señales de falso Hi-Res · corte en …".
3. Si tienes un archivo que sospechas inflado (un "24/96" que salió de un CD), repite: debe decir **Hi-Res dudoso** y aparecer la insignia **DUDOSO** junto a la calidad.
4. Si tienes archivos **MQA** (por ejemplo FLAC 24/48 o 24/44,1 de Tidal "Master" o de 2L), ponlos: debe aparecer **MQA** y la frecuencia original.
5. Vuelve al álbum en **Biblioteca**: las canciones ya analizadas muestran la insignia en la lista.
6. **Ajustes › Biblioteca › MQA y Hi-Res dudoso** muestra cuántas van.

**Ojo:** es una pista, no una condena. Un master real puede no tener nada sobre 22 kHz (por ejemplo, grabaciones antiguas). La **frecuencia original de MQA** la armé con lo que se sabe del formato y no pude comprobarla con un archivo MQA real: dime qué marca y qué esperabas.

**Mándame:** si alguna marca te parece equivocada, el nombre de la canción y **Ajustes › Diagnóstico › Copiar informe** (trae una línea "Análisis" con los números).

## 2. Descargas en segundo plano (D-141)

1. En un álbum de Dropbox (o Tidal, o un servidor) toca **Descargar**. En Android 13 o más (S24), la primera vez pide permiso para mostrar notificaciones: acéptalo.
2. Aparece la notificación **"Descargando N canciones"** con la barra de progreso.
3. **Cierra Nimbeat** desde las apps recientes (deslizándola). La notificación debe seguir y la descarga avanzar.
4. Cuando termine, la notificación desaparece. Abre la app: el álbum está disponible sin conexión.
5. Repite con un álbum grande y toca **Detener** en la notificación: lo que faltaba se cancela; lo ya descargado queda.
6. Empieza otra descarga, **apaga el teléfono** a la mitad y préndelo. Al abrir Nimbeat, debe retomar lo que faltaba.

**Qué debe pasar:** la descarga no se corta al cerrar la app y se puede detener desde la notificación.

## 3. Widgets (D-142)

1. Mantén presionada la pantalla de inicio › **Widgets** › **Nimbeat**. Hay dos: chico (4×1) y grande (4×2). Agrega los dos.
2. Sin nada sonando dicen **"Nada sonando"**; al tocarlos se abre la app.
3. Pon música: muestran portada, canción y artista; el grande suma el álbum y la calidad (por ejemplo "FLAC · 24/96").
4. Prueba **anterior, reproducir/pausar y siguiente** desde el widget, con la app abierta y con la app en segundo plano.
5. Cambia de canción desde la app o la notificación: el widget se actualiza en un segundo o menos.

Pruébalos también en el **G7** (Android 9), que usa otro tipo de pantalla de inicio.

## 4. Lo de antes sigue igual

Una pasada rápida: reproducir por el **Q11** (bit-perfect), por el **Quad DAC** del G7 y por **Bluetooth**. Nada de esto se tocó, pero la ruta de señal ahora tiene la etapa "Análisis".

## Qué mandarme

- Análisis: si las marcas MQA y DUDOSO te parecen correctas, y los casos raros.
- Descargas: si siguieron con la app cerrada, si **Detener** funcionó y si retomó al reiniciar.
- Widgets: cómo se ven en el S24 y el G7, y si los botones responden.
