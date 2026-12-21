#!/usr/bin/env python3
"""Lista, por archivo, las franjas de líneas que cambió el rediseño.

Uso (desde la raíz del repo):
    python docs/rediseno/revision/regenerar-rangos.py [BASE] [HEAD] [ruta ...]

BASE por defecto: 13ad21f (antes del rediseño). HEAD por defecto: HEAD.
Sin rutas, revisa app/src/main y library/src/main.
Los números de línea son los del archivo en HEAD. Úsalo si `main` avanzó y los
briefs ya no coinciden con las líneas.
"""
import re, subprocess, sys

base = sys.argv[1] if len(sys.argv) > 1 else "13ad21f"
head = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
paths = sys.argv[3:] or ["app/src/main", "library/src/main"]

def git(*a):
    return subprocess.check_output(["git", *a], text=True, encoding="utf-8")

for f in git("diff", "--name-only", base, head, "--", *paths).split():
    d = git("diff", "-U0", base, head, "--", f)
    rs = []
    for m in re.finditer(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", d, re.M):
        a = int(m.group(1)); n = int(m.group(2)) if m.group(2) is not None else 1
        if n:
            rs.append([a, a + n - 1])
    merged = []
    for a, b in rs:
        if merged and a - merged[-1][1] <= 6:
            merged[-1][1] = b
        else:
            merged.append([a, b])
    if merged:
        print(f, " ".join(f"{a}-{b}" for a, b in merged))
