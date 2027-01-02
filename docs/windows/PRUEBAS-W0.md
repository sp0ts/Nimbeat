# Pruebas de la W0 · Nimbeat Lab para Windows

Es una app de prueba: sin biblioteca, cuentas ni ecualizador. Sirve para decidir si WinUI 3 da una app ligera, fluida y con el aspecto de Ambient ([plan y metas](PLAN-W0.md)).

## Instalar

1. Descarga `nimbeat-lab-windows` desde la compilación de GitHub que se indica en el chat y descomprímelo.
2. Abre `NimbeatLab-0.1.0-instalador.exe`. No pide permisos de administrador. Windows mostrará una advertencia porque la app no tiene firma digital: **Más información › Ejecutar de todas formas**. Si lo bloquea el **Control inteligente de aplicaciones** de Windows 11, ese botón no aparece y no se puede hacer una excepción: la app necesita una firma digital de confianza, todavía pendiente.
3. Si prefieres no instalar nada, usa el ZIP portable: descomprímelo y abre `NimbeatLab.exe`.

Para quitarla: Configuración › Aplicaciones › Nimbeat Lab.

## Antes de empezar

- Conecta el Q11 por USB y anota si tienes instalado el driver de FiiO.
- Ten a mano un FLAC 16/44,1, uno 24/96, dos canciones seguidas de un disco sin pausas y un DSF en DSD64 y otro en DSD128.
- Cierra otras apps de música: el modo exclusivo necesita el DAC libre.

## 1. Aspecto

1. Abre la app. Con **⋮ › Abrir una carpeta…** elige un disco con portada (también puedes arrastrarlo a la ventana).
2. Compara *Reproduciendo* con la app de Android en la tableta: fondo con el color de la portada, vidrio, letra, botones y ruta de señal.
3. Cambia entre tema claro y oscuro desde **⋮**, agranda y achica la ventana, y abre **Cola** y **Ruta**.

**Lo importante:** ¿la reconoces como Ambient? ¿Se ve nítida y cuidada?

## 2. Peso y fluidez

1. Cierra la app y vuelve a abrirla: la segunda apertura es la que cuenta.
2. Toca el botón de arriba a la izquierda y desplázate por las 10.000 canciones con la rueda, con el panel táctil y arrastrando la barra. La primera vez tarda un poco en crear las portadas.
3. Vuelve, abre **Sonido** y toca **Medir el desplazamiento**. La lista se mueve sola unos 6 segundos.
4. Con música sonando, mira la memoria de Nimbeat Lab en el Administrador de tareas.

Metas: abrir en menos de 2 s, menos de 150 MB y sin tirones.

## 3. Sonido en el Q11

En **Sonido**, elige el Q11 y **Exclusivo**.

| Prueba | Qué debe pasar |
|---|---|
| FLAC 16/44,1 y 24/96 | El Q11 indica esa frecuencia. En **Ruta**: «Bit-perfect solicitado». |
| 10 minutos seguidos | Sin cortes al oído, y **Cortes: 0** en Sonido |
| Dos canciones de un disco sin pausas | Pasan sin silencio ni clic |
| De un 16/44,1 a un 24/96 | Sigue solo, con una pausa breve |
| DSD64 y DSD128 | El Q11 indica DSD. Si muestra PCM a 176,4 o 352,8 y suena ruido, baja el volumen y detén la canción |
| Avanzar, pausar y cambiar de canción | Responde al momento, sin ruidos |
| Volumen digital al 50 % | Baja el volumen, y Ruta pasa a «Sin pérdida, procesado» |
| **Compartido** | Suena junto a otras apps, y Ruta lo muestra como mezclado |

**Empieza con el volumen bajo**, sobre todo en DSD.

Si tienes el driver de FiiO, repite el 24/96 y el DSD64 sin él, o al revés. No hace falta si es una molestia.

## 4. Red lenta y desconexión

1. En **Sonido › Red lenta**, elige 500 KB/s. La canción empieza mientras «llega», y se puede saltar hacia adelante con una breve espera.
2. Con música sonando en exclusivo, desconecta el Q11. Debe aparecer un aviso, sin cerrarse la app ni pasar el sonido a los parlantes. Al reconectarlo, reproducir vuelve a funcionar.

## Qué enviarme

1. En **Sonido**, toca **Copiar informe** y pégalo en el chat. Trae el arranque, la memoria, la fluidez y el detalle de cada canción. Incluye los títulos de las canciones que probaste, pero no sus carpetas.
2. Qué te pareció el aspecto, y lo que no funcionó como dice la guía.
3. Si la app se cierra sola, el archivo `nimbeat-lab-error.txt` de la carpeta temporal (escribe `%TEMP%` en el Explorador).

## Qué no se pudo probar antes de dártela

GitHub la abre en un Windows sin tarjeta de sonido real, con un dispositivo virtual. Ahí se comprueban el modo exclusivo y el compartido, el gapless y la red lenta. **DoP, el Q11 y el aspecto en una pantalla real solo se pueden probar en tu PC.**
