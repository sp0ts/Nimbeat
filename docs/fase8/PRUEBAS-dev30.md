# Pruebas de la dev30 · Letras sincronizadas (fase 8a, D-133)

Instala `nimbeat-0.1.0-dev30.apk` encima de la dev29. La biblioteca, las playlists, Tidal y los ajustes se conservan: la base de datos se actualiza sola (agrega la tabla de letras).

Dónde se busca la letra, en orden: incrustada en el archivo → un `.lrc` con el mismo nombre en la misma carpeta → Tidal → LRCLIB (internet, sin cuenta). Gana la primera que esté sincronizada.

## 1. Letra incrustada

1. Reproduce una canción que sepas que trae la letra en el archivo (por ejemplo, una que en foobar o Mp3tag tenga el campo LYRICS o UNSYNCEDLYRICS).
2. Toca **Letras** en el reproductor.

**Qué debe pasar:** arriba dice **Del archivo · sincronizada** o **Del archivo · sin tiempos**. Si es sincronizada, la línea que suena va en blanco y al centro; tocar otra línea salta a ese momento.

## 2. Letra de internet (LRCLIB)

1. Reproduce una canción conocida sin letra en el archivo.
2. Abre **Letras**.

**Qué debe pasar:** en uno o dos segundos aparece con **LRCLIB · sincronizada** (si existe). Desplaza la lista con el dedo: deja de seguir la canción y aparece **Volver a la línea**; a los 4 segundos vuelve sola.

**Mándame:** cuántas canciones de unas 10 de tu biblioteca encontraron letra y si alguna salió de otra versión (desfasada o de otro tema).

## 3. Desfase y otra versión

1. Con una letra sincronizada, toca **⋮ › Ajustar desfase** y usa **Adelantar/Atrasar** (pasos de 0,25 s).
2. Toca **⋮ › Buscar otra letra**: aparecen los resultados de LRCLIB con **SINCRONIZADA / SIN TIEMPOS** y "misma duración" cuando calza. Elige otra.

**Qué debe pasar:** el desfase se guarda para esa canción (sale "desfase +0,25 s" arriba) y la letra elegida reemplaza a la anterior.

## 4. Quitar, escribir y sincronizar a mano

1. **⋮ › Quitar letra**: queda "Quitaste la letra" y no se vuelve a buscar sola. **Buscar de nuevo** la recupera.
2. **⋮ › Editar letra** (o **Escribir** / **Escribir o pegar** cuando no hay): pega una letra, o **Importar .lrc** desde el teléfono. Guarda.
3. Con una letra sin tiempos: **Sincronizar** → **Al inicio** → toca **Marcar línea N** justo cuando empieza cada línea. Si te equivocas, **Deshacer** vuelve un poco antes. Al final, **Guardar letra sincronizada**.

**Qué debe pasar:** la letra queda como **Tuya · sincronizada** y sigue la canción. Las tuyas nunca se reemplazan solas.

**Mándame:** si sincronizar a mano te resultó cómodo o si prefieres que exploremos sincronizar con IA.

## 5. Ajustes › Letras

1. **Ajustes › La app › Letras**: revisa el orden de búsqueda, el interruptor **Buscar en LRCLIB**, **Letras de Tidal** (solo con Tidal conectado), **Tamaño del texto** y los contadores.
2. Apaga **Buscar en LRCLIB** y abre una canción sin letra: debe decir que el archivo no trae letra y ofrecer **Buscar** y **Escribir o pegar**.
3. Modo avión con una canción que ya mostró letra: debe seguir viéndose (queda guardada).

## Si algo falla

Toca **Ajustes › Diagnóstico › Copiar informe** y mándamelo junto con el nombre de la canción.
