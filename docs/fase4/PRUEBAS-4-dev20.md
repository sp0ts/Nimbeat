# Fase 4: pruebas de la dev20

**Nimbeat 0.1.0-dev20** recoge tus comentarios sobre la dev19 (D-125). Se instala encima.

## Prueba 1: elegir cualquier salida del teléfono

1. Conecta el Q11 y reproduce algo. Abre **Reproducir en** (ícono de transmitir en Reproduciendo o en el minirreproductor). Deben aparecer el Q11, el **Altavoz del teléfono** y, si los tienes conectados, tus Bluetooth y audífonos con cable.
2. Elige **Altavoz del teléfono**: debe seguir sonando en el mismo punto por el altavoz, con el Q11 todavía conectado.
3. Vuelve al **Q11**: debe seguir en el mismo punto y con sus ajustes (modo, volumen).
4. Repite con el Q11 en **Exclusivo**. Al volver al altavoz, Android no usa el Q11 para otras apps hasta reconectar el cable (igual que antes). Lo importante es que Nimbeat pueda volver a usarlo en exclusivo.
5. Con un Bluetooth conectado, cambia entre Bluetooth, altavoz y Q11.
6. Conecta algo nuevo (por ejemplo, enciende el Bluetooth) con la música en pausa y dale a reproducir: debe sonar en lo recién conectado, como hace Android.
7. En la **ruta de señal**, la etapa *Salida* dice qué salida se pidió. Si alguna vez suena por otra, avísame con el modelo de teléfono.

## Prueba 2: Ajustes › Salidas

1. Las salidas aparecen agrupadas en **DAC USB, Bluetooth, Con cable, Altavoz y En tu red**, en dos columnas.
2. Toca el título de un grupo para plegarlo y otra vez para mostrarlo. Sal de la app y vuelve a entrar: debe recordarse.
3. Toca una salida y luego **Cambiar nombre**. Ponle otro nombre y **Guardar**: el nombre nuevo debe verse en Salidas, en Reproducir en, en Inicio y en Ajustes. Si lo dejas vacío, vuelve al original.
4. Renombra también un equipo DLNA o Chromecast.

## Prueba 3: aviso del volumen de Android

1. Por el altavoz, por Bluetooth o por DLNA ya **no** debe aparecer el aviso "El volumen de Android está al …".
2. Con el Q11 en **Compartido** y el volumen de Android bajo, el aviso aparece solo en la **ruta de señal**, como una etapa *Volumen*. Al subir el volumen de Android al 100 %, desaparece.

## Prueba 4: DLNA al pasar de canción

1. En el equipo DLNA, deja que pase solo de una canción a la siguiente. La pantalla de Nimbeat debería cambiar casi al mismo tiempo (antes tardaba 1 a 3 s).
2. Lo mismo en Chromecast.
