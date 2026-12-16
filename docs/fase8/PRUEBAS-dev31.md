# Pruebas de la dev31 · Tidal desde Buscar y "Atrás" (D-134)

Instala `nimbeat-0.1.0-dev31.apk` encima de la dev30. No cambia la base de datos: todo se conserva.

## Qué pasaba y qué se cambió

**Tidal desde Buscar.** Al tocar en Buscar una canción del catálogo de Tidal que **no** está en tu biblioteca, la app armaba la cola consultando la base de datos en el hilo de la pantalla. Android (Room) lo prohíbe y lanza un error; nadie lo atajaba y la app se cerraba. Desde la biblioteca no pasaba porque esas canciones ya traen todo lo necesario y no hacía esa consulta. La reproducción en sí (el motor, la descarga de Tidal) no tenía problema: es la misma que en la prueba de concepto.

- La consulta ahora va en un hilo de trabajo.
- Si algo inesperado falla al preparar canciones de Tidal, la app muestra un aviso en vez de cerrarse.
- Si la app llegara a cerrarse por otro motivo, **Ajustes › Diagnóstico › Copiar informe** trae al final "Último cierre inesperado" con la causa exacta.

**Atrás.** Antes cada pestaña tenía su propia pila y "Atrás" en la raíz de una pestaña iba a Inicio. Por eso, por ejemplo, abrir un artista desde Reproduciendo y volver te dejaba en el inicio de Biblioteca. Ahora la app guarda un historial de dónde estuviste y "Atrás" (el del teléfono y la flecha ‹ de cada página) vuelve exactamente ahí. Tocar **Ajustes** en el menú abre siempre su menú principal.

## 1. Tidal desde Buscar

1. **Buscar** › escribe un artista que esté en Tidal pero **no** en tu biblioteca.
2. En "En el catálogo de Tidal", toca una canción.
3. Repite con una canción que sí esté en tu biblioteca, y con un álbum del catálogo (**Reproducir** y **Aleatorio**).

**Qué debe pasar:** suena en pocos segundos, sin cerrarse. En Reproduciendo el origen dice Tidal y la cola trae las demás canciones del resultado.

**Mándame:** si alguna vez se cierra, **Ajustes › Diagnóstico › Copiar informe** y mándamelo (al final viene la causa).

## 2. Atrás vuelve a donde estabas

Prueba estos recorridos, tocando "Atrás" del teléfono y también la flecha ‹ de las páginas:

1. **Reproduciendo** › toca el artista o el álbum › Atrás → vuelves a **Reproduciendo**.
2. **Biblioteca** › un álbum › su artista › Atrás → el álbum › Atrás → Biblioteca.
3. **Reproduciendo** › panel **Ecualizador** › **Abrir ›** (abre Ajustes › Ecualizador) › Atrás → vuelves a **Reproduciendo**, no al menú de Ajustes.
4. **Inicio** › **Biblioteca** › **Buscar** › Atrás → Biblioteca › Atrás → Inicio.
5. **Reproduciendo** › **Letras** › ⋮ › **Editar letra** › **Sincronizar** › Atrás → Editar › Atrás → el panel de Letras.

**Qué debe pasar:** cada Atrás deja en la pantalla anterior, con la lista en la misma posición.

## 3. Ajustes abre el menú principal

1. **Ajustes** › **Fuentes y cuentas** › **Tidal**.
2. Ve a **Biblioteca** y toca **Ajustes** en el menú.

**Qué debe pasar:** aparece el menú principal de Ajustes, no la página de Tidal. Con Atrás vuelves a Biblioteca y después a Ajustes › Tidal, que es donde estabas antes.
