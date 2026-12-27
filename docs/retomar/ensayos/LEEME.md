# Ensayos de la sesión anterior

Simuladores, generadores al azar y mutaciones que usaron los subagentes. **No son pruebas del repositorio ni se fusionan:** las que valían ya están en `engine/src/test/cpp/host_tests.cpp` y en `app/src/test`.

Casi todos tienen escrita la ruta `/tmp/claude-0/s/419623225895/scratchpad/…`. Para usar uno, cópialo a una carpeta temporal y cambia esa ruta; `rev4a` era un worktree de la parte 1, con `engine/ffmpeg/out` y `engine/soxr/out` ya compilados.

| Carpeta | Para qué |
|---|---|
| `rev4c` | **El simulador de volumen del revisor** (`sim.cpp`; escenarios `s1.h` a `s8.h`; `build.sh <versión> <escenario> <salida>`): mira el volumen real cada milisegundo |
| `fix4b` | El mismo simulador ajustado (`all.sh`, `sum.py`), solo las pruebas de volumen (`vt.sh`) y mutaciones (`mut.py`) |
| `fix4a`, `rw4a` | Kernel USB y descriptores al azar, bytes contra la versión anterior (`bytes.cpp`), volumen y piso |
| `pr4a`, `pr4a-x` | Ensayo largo, medición del ecualizador, silencio, saltos |
| `pr4b` | Repetir una canción y ayudas de mutación |
| `pr3rev` | DAC y colas al azar para la elección de formato (D-292) |
| `pr2rev3`, `pr2rev4` | Lecturas fallidas, saltos, hilos (D-289 a D-291) |
