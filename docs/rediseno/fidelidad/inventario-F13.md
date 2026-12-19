# Inventario I-01 a I-85 · verificación F13

Verificación documental completada: cada fila de la tabla se contrastó con su destino en la app final y con las pantallas de las etapas 00–12. La suite completa de pantallas (`AppScreensTest`, 101 pruebas con 9 omisiones aceptadas) y las pruebas de biblioteca pasaron en CI; las filas con cambios de lugar o forma remiten a su decisión. No se detectó ninguna función eliminada.

## 5. Cobertura del inventario (I-01 a I-85)

Todas las funciones siguen. Las marcadas **"cambia"** cambian de lugar o de forma con aprobación del usuario.

| ID | Dónde queda | Nota |
|---|---|---|
| I-01 | Barra de 4 destinos / riel lateral | **Cambia** (D-153): Reproduciendo pasa a capa sobre el minirreproductor; Ajustes va dentro de You |
| I-02 | MiniPlayer | **Cambia**: "Reproducir en" pasa al chip de salida |
| I-03, I-04 | Navegación | Sin cambio |
| I-05 | Now Playing en dos columnas en tableta | Sin cambio |
| I-06 | Home: saludo + línea de estado | **Cambia** (H-2): el chip de salida vive en el minirreproductor |
| I-07 | Minirreproductor / tarjeta Retomar | **Cambia** (H-1) |
| I-08 | Home: Your library (nube) | **Cambia** (R-13) |
| I-09 | Home: estantes | "See all" a su vista (H-4) |
| I-10 | Home vacío | Sin cambio de función |
| I-11 | Library: filtros por fuente | **Cambia** (R-14): se quita la opción tarjetas/desplegable |
| I-12 | Library: subtítulo y nube de Home | Sin pérdida |
| I-13 | Library: pestañas | Orden nuevo; Catalogue con Tidal (L-1) |
| I-14, I-15 | Hoja de filtros y orden | Filtros activos visibles (L-2) |
| I-16 a I-20 | Library | Sin cambio de función; desplazamiento rápido nuevo (L-3) |
| I-21 | Álbum (línea "Plays from") e Información | L-4 |
| I-22 a I-24 | Detalles | Sin cambio |
| I-25 | QualityDot / sellos | Sin cambio |
| I-26 a I-28 | Menú ⋮, Información, Me gusta | También en Now Playing (N-2) y la notificación (O-3) |
| I-29 a I-35 | Playlists | Aviso de parcial (L-5) |
| I-36 a I-38 | Library › Tidal | Catalogue como pestaña (L-1) |
| I-39 a I-41 | Search | S-1 a S-4 |
| I-42 a I-48 | Now Playing | N-1 a N-3 |
| I-49 a I-51 | Now Playing / Home | Sin cambio |
| I-52 a I-54 | Letras | Sin cambio |
| I-55 a I-57 | Ruta de señal | 6 pasos con nombres claros, "Make it bit-perfect" (R-05) |
| I-58 a I-63 | Hoja de Sonido y You › Sound › Outputs | **Cambia** de lugar (D-153) |
| I-64 a I-67 | Ecualizador | Sin cambio de función |
| I-68 | You | **Cambia**: ajustes agrupados en You |
| I-69 a I-74 | You › Sources / Library / Storage / Sound | "Downloads & storage" pasa a "Storage" (Y-2) |
| I-75 | You › Appearance | **Cambia** (R-11): paletas como color de reposo; tema Sistema/Claro/Oscuro; idioma |
| I-76, I-77 | You › Advanced / About | + "Run setup again" |
| I-78 | Notificación | Me gusta y portada de la copia que suena (O-3) |
| I-79 | Widgets | Identidad Ambient (O-2) |
| I-80 | Android Auto | **Cambia** (O-4): Recent, Liked songs, Playlists, Albums; Artists dentro de Albums |
| I-81 a I-85 | Fuera de la app | Sin cambio de función |

**Cobertura: 85 de 85.** Funciones nuevas aprobadas por el usuario: desplazamiento rápido (L-3), deslizar la portada
(N-3), asistente de primer inicio (D-154), tema claro real (D-151), idioma inglés/español (D-152).
