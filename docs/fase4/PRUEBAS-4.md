# Fase 4: pruebas de salidas, Chromecast y DLNA

**Nimbeat 0.1.0-dev19** trae la fase 4 completa (D-124):

- **Salidas por dispositivo (4a):** cada DAC recuerda sus ajustes, y un selector **Reproducir en** para elegir dónde suena.
- **Servidor local (4b):** el teléfono le entrega la música a los equipos de la red, tal cual o convertida a PCM por el motor.
- **Chromecast (4c)** con el receptor estándar de Google.
- **UPnP/DLNA (4d):** televisores, streamers (WiiM, Bluesound…), Kodi, etc.

Se instala encima de la dev18 y no toca la biblioteca.

Lo que más me interesa: **pruebas 2 y 3**. Aquí no hay ningún Chromecast ni equipo DLNA, así que es la primera vez que esto suena en uno de verdad. Si algo falla, lo que más me sirve es **Ajustes › Diagnóstico › Copiar informe** justo después del fallo: ahí queda qué formato aceptó el equipo y qué se le mandó.

**Antes de empezar:** el teléfono y el equipo tienen que estar en la **misma Wi-Fi**. Si no tienes un equipo DLNA, puedes usar el LG V50 o el G7 como uno: instala **Kodi** (gratis en Play Store) y en *Ajustes › Servicios › UPnP/DLNA* activa "Permitir control remoto vía UPnP". En un PC con Windows también sirve el Reproductor de Windows Media clásico con "Permitir el control remoto del reproductor".

## Prueba 1: cada DAC recuerda sus ajustes

1. Conecta el **Q11**. En **Ajustes › Salidas** debe aparecer un chip **FiiO Q11** (o el nombre que informe) con el punto verde.
2. Elige **Exclusivo**, un volumen en exclusivo y una preferencia de DSD. Reproduce algo y baja el volumen a un valor que reconozcas.
3. Desconecta el Q11. En Salidas, toca el chip del Q11: debe decir **sin conectar** y mostrar los ajustes que dejaste, con el volumen guardado.
4. Cambia ahí el **Modo** a Compartido. Vuelve a conectar el Q11 y reproduce: debe usar Compartido sin que lo elijas de nuevo.
5. Sin DAC, el chip **Este teléfono** usa siempre la salida de Android, con el volumen de Android.
6. Si tienes el HiMAX a mano, conéctalo: debe aparecer como un chip aparte, y al principio toma los últimos ajustes que usaste con un DAC. Cámbialos y comprueba que el Q11 conserva los suyos.
7. **Olvidar este DAC** (con el DAC desconectado) lo saca de la lista.

## Prueba 2: Chromecast

1. Reproduce un álbum en el teléfono. En **Reproduciendo**, toca el ícono de transmitir (arriba, junto al volumen). Se abre **Reproducir en**: tu Chromecast debe aparecer en **En tu red** en unos segundos.
2. Elígelo. La canción debe seguir **en el mismo punto** en el Chromecast. Arriba dirá "En <tu Chromecast>".
3. Prueba pausa, seguir, adelantar con la barra, siguiente y anterior, y los **botones de volumen del teléfono** (con la pantalla encendida y apagada).
4. Toca el chip de calidad para abrir la **ruta de señal**. Para cada caso, anota qué dice en **Envío**:
   - un FLAC 16/44,1 y un 24/96 del teléfono: deben ir **originales**;
   - un FLAC 24/192: **convertido** a 96 kHz;
   - un DSF o DFF: **convertido** a PCM;
   - una canción de **Dropbox** que no esté descargada: **directo desde Dropbox** (el Chromecast la lee sin pasar por el teléfono).
5. Deja sonar un par de canciones seguidas: entre una y otra queda un silencio corto (el receptor de Google no hace gapless). Lo importante es que **pase sola** a la siguiente y que la pantalla de Nimbeat la siga.
6. Apaga la pantalla del teléfono unos 10 minutos con algo **del teléfono** (no de Dropbox): debe seguir sonando.
7. En **Reproducir en**, elige **Este teléfono**: debe volver al teléfono (o al Q11) en el mismo punto.

Si el Chromecast reproduce lo de Dropbox pero **no** lo que está en el teléfono, avísame: es una limitación posible del receptor de Google con direcciones sin cifrar de la red local, y tiene arreglo.

## Prueba 3: equipo DLNA

1. En **Reproducir en**, el equipo debe aparecer con su nombre y modelo. Elígelo.
2. En **Ajustes › Salidas › (el equipo)** aparece qué formatos acepta y si **recibe la siguiente por adelantado**. Anótalo.
3. Repite los pasos 3 y 4 de la prueba 2. En DLNA no hay "directo desde Dropbox": todo pasa por el teléfono.
4. Si el equipo recibe la siguiente por adelantado, escucha un álbum gapless (en vivo o música clásica): ¿hay corte entre pistas?
5. Si alguna canción falla, en Salidas cambia **Formato** a **Siempre PCM** y vuelve a probarla.

## Prueba 4: cambiar de destino y errores

1. Mientras suena en un equipo, edita la cola (quita la siguiente o agrega una con "Reproducir a continuación"): el equipo debe tocar la que corresponde.
2. Apaga el equipo (o desconéctalo de la corriente) mientras suena: a los pocos segundos Nimbeat debe avisar que se perdió la conexión y quedar en pausa. **Reproducir en › Este teléfono** debe seguir desde ahí.
3. Con algo sonando en un equipo, desactiva la Wi-Fi del teléfono: debe avisar y no quedarse colgado.

## Qué enviarme

- Para cada equipo: marca y modelo, qué formatos dijo que acepta, y qué decía **Envío** en la ruta de señal en cada caso de la prueba 2.
- Lo que no funcionó, con el **informe de Diagnóstico** copiado justo después.
- Si los perfiles del Q11 (y del HiMAX) se aplicaron solos al conectar.
