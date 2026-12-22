# Fase 1 aprobada
Base dc2ce48 en claude/festive-bardeen-b65fh0. Aprobado con los ajustes de revisión. GitHub Actions recibe las claves según el usuario.
Se usaron tres subagentes GPT, dos para planificación y uno para revisión. Sin invocaciones de Claude. Tokens, esfuerzo y tiempos por agente no disponibles.
F1-T1 aprobado por revisión GPT sin bloqueantes. Dos pruebas extraídas de TidalTest y tres de integración JVM con MockWebServer aprobadas. Android pendiente.

## Cierre F1 · Pausa para validación
F1-T1 y F1-T2 aprobadas sin rondas de corrección. Se comprobaron el alcance y git diff --check. Gradle generó BuildConfig con pares de ejemplo y sin claves. Compilaron la biblioteca y sus pruebas Kotlin. Pasaron cinco pruebas de TidalTest extraídas a JVM y tres pruebas adicionales en un arnés temporal con MockWebServer. Los reintentos resolvieron configuración del proxy, directorios de trabajo y JDK. Pendientes de verificación en Android por los siguientes motivos.

- Robolectric recibió HTTP 403 al descargar nativeruntime-dist-compat 1.0.20, también en el reintento.
- El NDK 28.2.13676358 requiere aceptar su licencia. No se completaron APK, lint ni pruebas de Compose.
- Falta verificar la compilación de GitHub Actions, las credenciales reales y el aspecto en dispositivo. No hay publicación remota.

En el APK de Actions, comprobar Ajustes → Fuentes y cuentas → Conectar Tidal. Probar acceso web, reinicio y cierre de sesión. Repetir con código y cancelar un intento. Pendientes F2 biblioteca y reproducción y F3 Dropbox.

| Trabajo | Modelo | Invocaciones de subagente | Esfuerzo, tokens y duración |
|---|---|---|---|
| Coordinación F1 | GPT | 1 | Sin datos |
| F1-T1 ejecución y revisión | GPT | 2 | Sin datos |
| F1-T2 ejecución y revisión | GPT | 2 | Sin datos |
| Apoyo JVM | GPT | 1 | Sin datos |

Total de la fase, seis invocaciones GPT y ninguna de Claude. Sin métricas de consumo de la CLI. Registros locales en logs/compile, logs/config, logs/pairs2, logs/jvm2 y logs/robo.

## Fase 2 · Biblioteca y audio
Fase 1 publicada en 4996e4a. F2-T1 incluye TidalApi.kt para validar la paginación antes de retirar pistas.
Aprobado por revisión GPT tras una corrección de playlists incompletas en caché y red. Compilación Kotlin correcta. 16 pruebas de paginación y 6 pruebas de API en JVM aislada. Pendiente integración Android.

## Cierre F2 · Validación en Android

- F2-T1 aprobado en 675abaa tras una corrección. Las lecturas parciales, los errores 429 y 500 y la cancelación no se interpretan como bajas confirmadas. Se conservan la agrupación y la selección de copias.
- F2-T2 aprobado sin correcciones. Renovación de URL DASH desde la posición correcta. Se comprueba FULL por ambos accesos, avance, cambio de formato y orden de cola mixta.
- Gradle compiló la biblioteca y sus pruebas Kotlin. Pasaron 12 pruebas de TidalTest extraídas a JVM y 16 de paginación en un arnés temporal. Se comparó con FFmpeg la salida DASH con el FLAC de referencia. La regresión de caducidad se reprodujo antes y pasó después.
- En el entorno local continúan el error 403 del runtime de Robolectric y el bloqueo de licencia NDK. La verificación completa de Android se delega en GitHub Actions. Los registros locales están en logs/f2fix, logs/f2pagination, logs/f2audio, logs/f2dash y logs/f2tests.
- En dispositivo, sincronizar dos veces, comprobar una pista con dos fuentes y reproducir una pista exclusiva de TIDAL seguida de una local. Avanzar y verificar la reproducción hasta el final. Falta validar con cuenta real y la fase 3 de Dropbox.

| Actividad | Modelo | Invocaciones | Tiempo, esfuerzo y tokens |
|---|---|---|---|
| Coordinación | GPT | 1 | Sin datos |
| F2-T1 ejecución, pruebas y revisión | GPT | 6 | Sin datos |
| F2-T2 ejecución, pruebas y revisión | GPT | 3 | Sin datos |

Diez invocaciones de subagentes GPT. Ninguna de Claude. Pausa al cierre de fase.

## Fase 2.1 · Sincronización y calidad de TIDAL
Base 638dc81 de festive. Autorizado publicar solo en claude/festive-bardeen-b65fh0 para generar el APK de GitHub Actions. No modificar main ni fusionar el PR.
- F2.1-T1 permite continuar tras un elemento ausente, recuperar un álbum por items y ver la lista en Ajustes. Aísla datos por cuenta y recupera el corazón si la canción vuelve a estar disponible.
- F2.1-T2 separa las mediciones por variante y revisión. Las tasas estimadas se marcan con ≈. La caché temporal de audio anterior se repuebla al reproducir. Sin migración de Room.
- Revisión independiente aprobada tras corregir el aislamiento de cuenta, los favoritos recuperados y la caché sin metadatos. La primera ejecución de corrección de tidal_21 se interrumpió por límite de uso y se reanudó con el mismo agente. Ver revisiones/F2.1-modelos.md. Consumo de tokens por tarea no disponible.
- Compilaron app, biblioteca y pruebas Kotlin en una comprobación local sin CMake. Pasaron 16 pruebas JVM aisladas y cinco casos de lectura simulada del álbum 196559653. La integración Android y el APK se verifican en Actions. Falta comprobar la cuenta real en el dispositivo.
