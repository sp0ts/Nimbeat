# Auditoría final y cobertura del inventario

## 1. Contraste (WCAG 2.2 AA: texto ≥ 4,5:1, texto grande e íconos ≥ 3:1)

Medido con la fórmula de luminancia relativa de WCAG sobre los tokens de `02-sistema-de-diseno.md`.
El vidrio se calcula mezclado con `bg`.

| Par | Claro | Oscuro | Resultado |
|---|---|---|---|
| `ink` sobre `bg` | 16,54 | 16,70 | Cumple AAA |
| `muted` sobre `bg` | 6,64 | 10,10 | Cumple |
| `muted` sobre `glass` | 7,04 | 8,58 | Cumple |
| `muted` sobre `sheet` | 6,88 | 9,14 | Cumple |
| `onPrimary` sobre `primary` | 18,11 | 16,70 | Cumple AAA |
| `ok` sobre `okBg` (claro) / `bg` (oscuro) | 5,86 | 11,51 | Cumple |
| `warn` sobre `warnBg` / `bg` | 6,79 | 11,52 | Cumple |
| `bad` sobre `badBg` / `bg` | 6,09 | 9,59 | Cumple |
| `muted` sobre la mancha más saturada de la malla de ejemplo | 4,83 | 7,38 | Cumple, con poco margen en claro |

**Riesgo:** la malla depende de la portada. Por eso la regla N-4 (ajustar el tono hasta 4,5:1 o caer al color de
reposo) es obligatoria y se prueba con portadas casi blancas, casi negras y muy saturadas.

**Prototipos:** se corrigieron en la Fase 5 el botón activo del reproductor en claro (no se veía), el ícono de
reproducir de los widgets claros y textos que se cortaban.

## 2. Accesibilidad

| Criterio | Estado en el diseño | Nota para la implementación |
|---|---|---|
| Áreas táctiles ≥ 44 px (2.5.8) | Cumple: chips 36 dp de alto con área de 48 dp, botones redondos 48 dp | Usar `minimumInteractiveComponentSize` |
| Color no es el único medio (1.4.1) | Cumple: calidad con punto + forma + palabra; fuentes con nombre | — |
| Foco visible y orden (2.4.7, 2.4.3) | Cumple en los prototipos | En Compose, `focusable` con anillo de 2 dp `ink` |
| Nombres accesibles | Cumple: todos los botones de ícono tienen etiqueta | `contentDescription` desde `strings.xml` |
| Tamaño de texto del sistema (1.4.4) | Cumple: todo en `sp`, filas crecen en alto | Probar con 200 % |
| Reducir movimiento (2.3.3) | Cumple: sin desplazamientos ni bucles | Leer `ANIMATOR_DURATION_SCALE` |
| Arrastrar tiene alternativa (2.5.7) | Cumple: reordenar con menú "Move up/down"; deslizar portada tiene botones | — |
| Estados anunciados | Cumple: cambios de estado en `liveRegion` (snackbar, banners) | `semantics { liveRegion = Polite }` |
| Idioma | Inglés y español, la app sigue el idioma del sistema o el elegido | Recursos `values` y `values-es` |

## 3. Estados (cada pantalla principal)

| Pantalla | Carga | Vacío | Error | Éxito |
|---|---|---|---|---|
| Home | Skeleton de nube y estantes | "Add your music" | Banner por fuente | "All sources up to date" |
| Library | Skeleton de cuadrícula + progreso por fuente | Sin fuentes / fuente sin canciones | Fuente sin conexión con copia alternativa | Filtros con cantidad |
| Now Playing | Skeleton de portada | "What shall we play?" | "Try another copy" | Ruta "nothing changed" |
| Search | Skeleton de filas | Recientes | Sin conexión: solo local | Top result |
| You / Sources | Progreso por fuente | "Add a source" | "Sign in again" | "Synced 5 min ago" |
| Asistente | Búsqueda de música y DAC | Sin música en el teléfono | Conexión fallida con Reintentar | Resumen |

## 4. Rendimiento

| Regla | Cómo se cumple |
|---|---|
| 60 fps | Malla dibujada una vez por canción en un `Brush` cacheado, no por cuadro. Vidrio sin desenfoque en tiempo real (translucidez simple): el desenfoque real (`RenderEffect`) solo en Android 12+ y solo en la barra, apagable |
| Respuesta < 100 ms | Estados presionados inmediatos; la navegación cambia antes de cargar datos |
| Animaciones 150–300 ms | Tokens `motion.*` |
| Skeletons | Componente `Skeleton` en lugar de spinners |
| Listas virtualizadas | `LazyColumn` / `LazyVerticalGrid` con `key` estable (ya se usa hoy) |
| Carga diferida | Portadas con caché en memoria y disco (ya existe `ArtStore`), tamaño según la celda |
| Color de la portada | Se calcula fuera del hilo principal una vez por canción (ya existe `CoverColor`) |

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
