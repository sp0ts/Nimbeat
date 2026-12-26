# Pruebas: el reproductor en las notificaciones (D-299)

Qué cambió: el reproductor vuelve a las notificaciones y a la pantalla bloqueada, y con eso la música no debería cortarse cuando Nimbeat está detrás de otra app o la pantalla está apagada.

**Antes de empezar, pon el volumen bajo** (el del teléfono y, con el DAC, la perilla). Instala la versión nueva, abre Nimbeat y deja activadas sus notificaciones.

Haz las pruebas en el S24, **una vez con audífonos Bluetooth y otra con el DAC USB**. Usa una lista de varios discos, con canciones de 44,1 y de 96 kHz.

## 1. Se ve el reproductor

1. Pon una canción. Baja la barra de notificaciones: aparece el reproductor, con la portada, el título y los botones de anterior, pausa, siguiente y corazón.
2. Apaga y enciende la pantalla: el reproductor está también en la pantalla bloqueada.
3. Toca **Siguiente** un par de veces: la portada y el título cambian con la canción.

## 2. No se corta

1. Deja Nimbeat sonando, abre otra app (que no tenga sonido) y úsala **30 minutos**.
2. Vuelve a Nimbeat, apaga la pantalla y deja sonar **otros 30 minutos**.
3. La música no debe parar en ningún momento.

## 3. Pausa desde la notificación

1. Con la pantalla bloqueada, toca **Pausa** en el reproductor y luego **Reproducir**: sigue donde estaba.
2. Pausa, espera **15 minutos** con otra app delante y toca **Reproducir** en la notificación: vuelve a sonar.

## 4. Entre canciones de distinta frecuencia

Con la pantalla apagada, deja que una canción de 44,1 kHz termine sola y empiece una de 96 kHz (y al revés). La segunda suena sola, sin tener que abrir Nimbeat, y el reproductor sigue a la vista. Con el DAC puede haber un silencio corto: es normal.

## 5. Quitar la notificación

Nimbeat no tiene un botón Detener. Pausa, espera **unos 10 minutos** y desliza el reproductor para quitarlo: se quita y no vuelve solo. Si tus audífonos tienen un botón de detener, úsalo: la notificación se queda, y también se puede quitar deslizándola.

## Si algo falla

Anota la hora, con qué audífonos o DAC era, qué app tenías delante y si la pantalla estaba apagada. Abre Nimbeat y manda el informe de **Tú › Diagnóstico**.
