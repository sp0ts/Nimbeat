# Plan de implementación por etapas

Regla general (D-166): **cada etapa compila y deja la app usable**. No se borra ninguna función; las pantallas viejas
siguen funcionando hasta que su reemplazo esté listo. Cada etapa se prueba en los dispositivos del usuario (S24, V50,
G7 con el FiiO Q11) antes de la siguiente.

| Etapa | Contenido | Riesgo | Estado |
|---|---|---|---|
| E1 | **Tokens y tema.** Esquemas Ambient claro y oscuro, tema Sistema / Claro / Oscuro, Hanken Grotesk, color de reposo con las 6 paletas. El objeto `Nb` mantiene su API para que todas las pantallas actuales tomen los colores nuevos sin tocarlas. Malla de fondo. | Bajo: solo color y tipografía | Ver "Avance" |
| E2 | **Navegación de 4 destinos.** Home · Library · Search · You; Reproduciendo como capa desde el minirreproductor; chip de salida en el minirreproductor que abre la hoja de Sonido; Ajustes dentro de You. | Medio: toca `RootScreen` | Ver "Avance" |
| E3 | **Asistente de primer inicio** con recursos en inglés y español, guardado del avance y "Run setup again". | Bajo: pantalla nueva | Ver "Avance" |
| E4 | **Home** (D-159): línea de estado, nube de fuentes, retomar condicional, "See all" a su vista. | Bajo | Pendiente |
| E5 | **Library** (D-160): filtros por fuente con cantidad, cabecera que se reduce, filtros visibles, desplazamiento rápido, línea "Plays from", playlists parciales. Quitar la opción tarjetas/desplegable. | Medio: pantalla grande | Pendiente |
| E6 | **Now Playing** (D-161, D-158): franja con el paso cambiado, menú ⋮, "Playing from" enlace, deslizar portada, ruta de 6 pasos, "Make it bit-perfect". | Medio: requiere datos del motor | Pendiente |
| E7 | **Search** (D-162). | Bajo | Pendiente |
| E8 | **You y Fuentes** (D-163): estados por fuente, perfil, "Downloaded music", "Storage". | Bajo | Pendiente |
| E9 | **Textos a recursos** (D-152) en todas las pantallas existentes, inglés por defecto y español. | Bajo pero largo | Pendiente |
| E10 | **Fuera de la app** (D-164): widgets Ambient, Me gusta en la notificación, pestañas de Android Auto. | Medio: Media3 | Pendiente |
| E11 | **Pulido y auditoría en dispositivo**: contraste con portadas extremas, 200 % de texto, TalkBack, reducir movimiento, perfiles de rendimiento. | — | Pendiente |

## Cómo probar cada etapa

1. Compilar `assembleDebug` e instalar sobre la versión actual (los datos se conservan).
2. Recorrer: primer inicio (borrar datos de la app), cambiar tema, cambiar idioma del sistema, las 4 pestañas,
   abrir y cerrar Reproduciendo, chip de salida, Atrás desde cada pestaña.
3. Con el Q11: confirmar que la ruta y el sello de calidad siguen diciendo lo mismo que antes (el rediseño no toca el motor).

## Avance

Se actualiza al cerrar cada etapa.
