# Fase 3a: pruebas de la interfaz nueva

**Nimbeat 0.1.0-dev17** cambia toda la interfaz, según la maqueta aprobada (D-121, D-122):

- **Menú inferior fijo** con 5 pestañas: Inicio · Biblioteca · Reproduciendo · Buscar · Ajustes. Encima va el minirreproductor, que se oculta en Reproduciendo.
- **Ajustes nuevo:** tarjetas de estado arriba, la cadena "Del archivo al oído" (01 a 07), "La app" y un buscador de ajustes.
- **Letras Manrope y JetBrains Mono** y **6 paletas** que cambian toda la app al instante.
- Las fuentes, las descargas y la caché salieron de la Biblioteca: ahora están en **Ajustes › 01 Fuentes y cuentas** y **03 Descargas y caché**.
- Inicio, Buscar y Reproduciendo son provisionales: su diseño final llega en la 3b, 3c y 3d.

Se instala encima de la dev16. La biblioteca, las descargas y los ajustes de salida se conservan.

Lo que más me interesa: **pruebas 1, 4 y 5**. La 5 revisa un fallo que encontré y que venía desde la fase 1.

## Prueba 1: navegar

1. Abre la app. Toca cada pestaña del menú: Inicio, Biblioteca, Reproduciendo, Buscar y Ajustes. Ningún texto del menú debe verse cortado.
2. En Biblioteca abre un álbum y vuelve con la flecha de arriba y con el gesto o botón **atrás** de Android. Haz lo mismo con un artista.
3. Desde una pestaña que no sea Inicio, el **atrás** de Android te lleva a Inicio. En Inicio, sale de la app.
4. Toca de nuevo la pestaña en la que estás (por ejemplo Ajustes estando en un submenú): vuelve a su primera página.
5. Reproduce algo. El minirreproductor aparece sobre el menú en todas las pestañas menos en Reproduciendo. Pausa y "siguiente" desde ahí deben funcionar.

## Prueba 2: Ajustes

1. En Ajustes revisa las tarjetas de arriba: **Sonando en** (tu salida y, si está sonando, si es bit-perfect), **Biblioteca** (canciones y fuentes) y **Espacio**.
2. Entra a cada paso de la cadena: Fuentes y cuentas, Biblioteca, Descargas y caché, Reproducción, Motor y Salidas. **Ecualizador** está en gris porque llega en la fase 5.
3. En **01 Fuentes y cuentas**, toca **Opciones** en tu Dropbox. "Organizar por" y "Portada" se ven en gris con "3B": se activan en la siguiente subfase. **Actualizar** debe funcionar desde ahí y desde la lista.
4. En el buscador de arriba escribe "dsd", "caché" y "reloj". Cada resultado debe llevarte a su página.
5. En **Apariencia** prueba las 6 paletas. Toda la app debe cambiar de color al instante. Cierra la app del todo y ábrela: debe mantener la paleta elegida.

## Prueba 3: lo que ya existía, en su lugar nuevo

1. **Ajustes › 07 Salidas** tiene todo lo de la pantalla de pruebas anterior: modo, volumen, DSD y reloj del DAC (el reloj aparece solo en exclusivo y con un DAC de varios relojes). Con el Q11 en Exclusivo, cambia el volumen y el modo de volumen.
2. **Reproduciendo** tiene una barra de volumen y el botón **Salida ›**, que lleva a Salidas.
3. **Ajustes › Diagnóstico** tiene "Copiar informe", "Compartir" y el registro.
4. **03 Descargas y caché**: el límite de la caché y "Vaciar caché" funcionan igual que en la dev16.
5. En **02 Biblioteca**, cambia **Artistas** a "De cada canción": en Biblioteca › Artistas deben aparecer también los artistas invitados.

## Prueba 4: Reproducción (ajustes nuevos que ya funcionan)

1. **Pausa larga:** elige "15 min". Pausa una canción y vuelve a los 6 minutos: al reanudar debe sonar al instante (con la dev16 a los 5 minutos se cerraba la salida). Con "Nunca" no debe cerrarse.
2. **Pausar si otra app empieza a sonar:** apágalo y reproduce un video en otra app. Nimbeat debe seguir sonando (en Compartido o Sistema se mezclan las dos). Vuelve a encenderlo: ahora debe pausar.
3. **Retomar tras una llamada:** apágalo y haz que te llamen (o usa el asistente). Al terminar, Nimbeat debe quedar en pausa, sin retomar solo. Encendido, debe retomar como en la dev11.

## Prueba 5: desconectar audífonos o el DAC (fallo corregido)

Encontré que, desde la fase 1, el reproductor registraba los avisos de "audífonos desconectados" y "DAC USB desconectado" **antes de crearlos**, así que Android nunca se los entregaba.

1. Con **Pausar al desconectar** encendido, reproduce con audífonos Bluetooth o con cable en modo **Sistema**. Desconéctalos: Nimbeat debe pausar, sin seguir por el altavoz.
2. En **Automático**, haz que pase a Exclusivo (por ejemplo con un DSD o un archivo de 88,2 kHz en el S24). Desconecta el Q11 y vuelve a conectarlo. Al reproducir algo normal, debe volver a **Compartido**: Ajustes › Salidas debe decir "Ahora en compartido".
3. Con el Q11 en Exclusivo, desconéctalo mientras suena: debe detenerse con el aviso "Se desconectó el DAC", y la tarjeta **Sonando en** de Ajustes ya no debe mostrar el Q11.

## Qué mandarme

- Capturas de lo que se vea mal: textos cortados, cosas encimadas o colores que no se lean bien en alguna paleta.
- Si alguna prueba falla, el informe de Ajustes › Diagnóstico › Copiar informe.
- Lo que te gustaría cambiar del diseño ahora que lo ves en el teléfono.
