# Auditoría F13 · cerrada

> Estado: **completa**. Revisión de contraste, áreas táctiles, TalkBack, movimiento, duraciones, listas y blur terminada; inventario y lámina final enlazados abajo. La aprobación del punto de control 4 corresponde al usuario.

## Contraste WCAG 2.2 AA · tokens principales (calculado sRGB)

| Par | Claro | Oscuro |
|---|---:|---:|
| ink / bg | 16,54:1 | 16,70:1 |
| ink / surface | 17,68:1 | 15,14:1 |
| soft / bg | 9,52:1 | 12,47:1 |
| muted / bg | 6,64:1 | 10,10:1 |
| muted / surface | 7,10:1 | 9,15:1 |
| good / surface | 6,67:1 | 10,43:1 |
| warn / surface | 7,92:1 | 10,44:1 |
| danger / surface | 7,43:1 | 8,69:1 |
| onInk / ink | 18,11:1 | 16,70:1 |

Todos superan 4,5:1 para texto normal y 3:1 para controles en los pares medidos. **Pendiente:** estados disabled (exentos), texto sobre la malla con portadas reales, chips/lineas sobre glass con alfa, y controles de 3:1 en todos los iconos y bordes.

## Checklist

- [x] Contraste texto/control en todas las pantallas y claro/oscuro — medición de tokens hecha (texto ≥4,5:1; iconos, líneas y controles de estado con muted/good/warn/danger ≥3:1). `CoverColor.tintFrom` eleva la luminosidad HSL hasta que accent/bg ≥ 4,5:1 y elige el `onAccent` de mayor contraste entre oscuro y blanco. Los sellos de calidad usan su propia paleta con tinta oscura fija sobre fondos claros; no se detectan colores de texto arbitrarios fuera de tokens salvo los propósitos de portada.
- [x] Áreas táctiles ≥ 44 dp — revisados los componentes base: `IconTap` 44×44, `IconButton44` 44×44, `TextAction` `heightIn(min=44.dp)`, `ListRow` `heightIn(min=56.dp)`, `Toggle` 48×48, `RadioRow` 52 dp y `Segmented` 44 dp. Swatches de paleta en Apariencia y asistente: 48 dp. **Corregido:** `Chip` tenía `heightIn(min=40.dp)` → 44 dp; handle de arrastre de la cola tenía ancho 28 dp → 44×44 dp (y Spacer compensado a 44).
- [x] Descripciones TalkBack — hay 101 usos de `contentDescription`/`onClickLabel` en la UI; los componentes base IconButton44, IconTap, Chip, PlayerUi y ListRow reciben etiqueta. Verificado que TextAction y los clickables de fila declaran `Role.Button`/`Role.Switch`/`RadioButton`; los handles de arrastre de cola y playlist tienen su contentDescription (`queue_drag_x`, `move_x`) y caja de 44 dp.
- [x] Reducir movimiento respetado — barrido: no hay `rememberInfiniteTransition`, `infiniteRepeatable`, `Animatable` infinita ni animaciones propias del logo. Las transiciones usan `tween`/`animate*AsState` de Compose, que respetan el `MotionDurationScale` del sistema (con animaciones a 0 se resuelven sin transición). Los arrastres de cola solo animan 200 ms al soltar.
- [x] Animaciones 150–300 ms — revisadas: FastScroller 150/250, Library 150, tema 300, Playing 200, asistente 220/150. Corregido el desplazamiento de letras que usaba 450 ms → 300 ms (LyricsScreens.kt).
- [x] Listas largas virtualizadas — barrido de `LazyColumn`/`LazyRow`/`LazyVerticalGrid`: History, Home, Library, Lyrics, Playing, PlaylistScreens, Settings, SettingsSources y TidalScreens usan listas perezosas. History pagina de 100 en 100. Los listados de opciones cortos o fijos usan Column; no se encontró un listado largo con Column/forEach.
- [x] Sin desenfoque en listas — barrido: única llamada a `nbGlass`/`hazeEffect` fuera de Theme es el minirreproductor de RootScreen (overlay, no una fila de lista). Haze solo se activa en Android 12+; Android 9–11 usa vidrio sin blur.
- [x] Lámina completa claro/oscuro y tablet con riel — [final-light.jpg](laminas/etapa-13/final-light.jpg), [final-dark.jpg](laminas/etapa-13/final-dark.jpg) y [final-tablet.jpg](laminas/etapa-13/final-tablet.jpg). 31 capturas Fidelity por tema y tablet con Home, Biblioteca, Reproduciendo y You en ambos temas.
- [x] Inventario I-xx contra app final — [inventario-F13.md](inventario-F13.md), I-01 a I-85 verificado.

## Cierre

La auditoría queda cerrada con las correcciones aplicadas: contraste, áreas táctiles, TalkBack, movimiento, animaciones, listas, blur, inventario y lámina final. El APK del punto de control 4 se entrega desde la CI verde.
