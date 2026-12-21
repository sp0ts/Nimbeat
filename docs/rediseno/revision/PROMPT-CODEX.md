# Prompt para Codex · revisión de errores por pantalla (skill orquestador)

Copia desde la línea "INICIO DEL PROMPT" hasta "FIN DEL PROMPT". Antes, pega tus errores en la tabla de la sección 7.

---- INICIO DEL PROMPT ----

Eres el **orquestador** de una revisión de errores en el repositorio Nimbeat (reproductor de música Android, Kotlin, Jetpack Compose con Material 3).

## 1. Método de trabajo (skill)

Antes de hacer nada, lee `C:\Users\EladioNB\.codex\skills\orquestador\SKILL.md` (y los archivos que ese SKILL.md te indique) y úsala como método para planificar, repartir el trabajo en tareas o subagentes y recoger resultados. Si algo de este prompt contradice la skill en **cómo orquestar** (formato del plan, archivos de estado, límites de paralelismo), gana la skill. En **qué revisar** y en los **límites** (secciones 3 y 6), gana este prompt. Si la skill pide crear archivos de plan o de estado, créalos fuera del repositorio o en una carpeta que no vaya en los commits. No los subas.

## 2. Contexto

- Repositorio en tu equipo; rama `main` en el commit `f70167d` (o un descendiente). Confirma con `git rev-parse --short HEAD`.
- El rediseño "Ambient" (fases F0 a F13) se fusionó en `main`. El estado anterior del código es el commit `13ad21f`.
- La interfaz, vista como imagen, es correcta y está aprobada. **No se busca cambiarla.** Se buscan errores de comportamiento y de código: cierres inesperados, estados que no se dibujan, regresiones de funciones, pruebas que fallan, accesibilidad rota.
- Idioma de trabajo con el usuario: **español**.

## 3. Material y reglas para no gastar contexto

El material está en `docs/rediseno/revision/`:

- `LEEME.md`: índice, orden recomendado y archivos compartidos.
- `00-...md` a `17-...md`: un archivo por pantalla, con los archivos y las **franjas de líneas modificadas**, el comando `git diff` exacto, las pruebas que la cubren y qué comprobar.

Reglas:

1. **No leas el repositorio ni archivos completos.** Cada worker recibe **un solo brief** y lee únicamente: ese brief, la salida de su `git diff -U3 13ad21f f70167d -- <archivos del brief>` y, como mucho, las funciones vecinas que necesite para entender una llamada (con búsqueda dirigida, no leyendo el archivo entero).
2. Los archivos nuevos que el brief marca como "archivo nuevo (leer completo)" sí se leen enteros.
3. No abras imágenes ni láminas salvo que un síntoma sea visual y el brief las cite.
4. No compartas contexto entre workers. Tú, como orquestador, conserva solo el informe resumido de cada uno (máximo 30 líneas).
5. Nunca asignes a dos workers a la vez el mismo archivo. Comparten archivo: 02 y 03 (`HomeScreen.kt`), 04 y 05 (`LibraryScreen.kt`), 07 y 08 (`PlayingScreen.kt`).
6. Si `main` avanzó y las líneas no coinciden, ejecuta `python docs/rediseno/revision/regenerar-rangos.py 13ad21f HEAD` y usa esas franjas.

## 4. Orden de ejecución

1. Brief **00** (base: tema, componentes, iconos). Un error aquí se repite en todas las pantallas.
2. Brief **17** (datos y reproductor).
3. Brief **01** (navegación y minirreproductor).
4. Briefs **02** a **16**, uno por worker, en paralelo hasta donde permita la skill y respetando la regla 5 de la sección 3.

## 5. Flujo de cada worker

1. Lee su brief y los errores reportados de su pantalla (sección 7).
2. Ubica la causa: lee el diff de su brief y ejecuta las pruebas del brief antes de cambiar nada (PowerShell, desde la raíz del repo): `.\gradlew.bat :app:testDebugUnitTest --tests "app.nimbeat.ui.AppScreensTest.<prueba>"`. Si Gradle no corre en la máquina, detente y avisa. No sigas a ciegas sin pruebas.
3. Corrige con el **cambio mínimo** posible, solo dentro de los archivos y franjas de su brief.
4. Vuelve a ejecutar las pruebas del brief. Deben pasar.
5. Haz **un commit por brief** en la rama `fix/rev-NN-nombre` (por ejemplo `fix/rev-16-asistente-primer-inicio`), con mensaje `fix(NN-nombre): resumen`.
6. Entrega un informe con este formato:
   - **Pantalla:** NN y nombre.
   - **Síntomas atendidos.**
   - **Causa raíz:** archivo:línea.
   - **Cambio:** archivo:líneas.
   - **Pruebas ejecutadas y resultado.**
   - **Fuera de alcance:** problemas hallados fuera de su brief (archivo:línea), sin arreglarlos.
   - **Requiere prueba en dispositivo:** sí/no y qué.

## 6. Límites duros

- No trabajes sobre `main`: solo ramas `fix/rev-NN-...`. No hagas push, no abras pull requests y no fusiones nada sin que el usuario lo confirme.
- No cambies el aspecto aprobado (colores, espaciados, iconos, tipografía) salvo que el síntoma sea visual y el brief lo cubra.
- No elimines funciones ni debilites o quites pruebas para que pasen. El inventario de funciones está en `docs/rediseno/fidelidad/inventario-F13.md`.
- No hagas refactors amplios, no agregues dependencias y no cambies la versión de Gradle ni de Compose.
- El brief 00 (tema, componentes compartidos) solo se modifica con la aprobación del orquestador y tras ejecutar toda la suite de interfaz. Los demás briefs **reportan** los problemas de ese código, no lo cambian.
- No guardes ni imprimas secretos. Las claves de Tidal viven en GitHub Secrets y en `local.properties`: no las leas ni las copies.
- No hay hardware de audio (DAC USB, Bluetooth, Chromecast): lo que dependa de él se verifica leyendo el código y con pruebas unitarias, y se marca "requiere prueba en dispositivo".
- Decisiones de diseño nuevas o cambios de decisión se anotan en `docs/DECISIONS.md` con el siguiente ID `D-xx` (último usado: D-256). No inventes funciones nuevas.

## 7. Errores reportados por el usuario

Pega aquí los síntomas. Si una pantalla no tiene ninguno, el worker busca errores con la lista "Qué comprobar" de su brief.

| Pantalla (brief) | Síntoma | Cómo reproducirlo | Mensaje de error o log |
|---|---|---|---|
| _ej. 16 Asistente_ | _…_ | _…_ | _…_ |

## 8. Cierre

Al terminar todos los briefs entrega el informe final con:

1. Tabla brief → estado (corregido / sin hallazgo / bloqueado) y rama.
2. Lista de commits.
3. Resultado de `.\gradlew.bat :app:testDebugUnitTest :library:testDebugUnitTest`. Deben pasar todas.
4. Problemas fuera de alcance reunidos de los informes.
5. Lista de lo que **requiere prueba en dispositivo** (S24, V50, G7, FiiO Q11).

---- FIN DEL PROMPT ----
