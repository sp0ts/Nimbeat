"""Arma láminas lado a lado: referencia del prototipo a la izquierda, captura de la app a la derecha.

Uso: python3 laminas.py <capturas de la app> <carpeta de salida> [prefijo]
  - <capturas de la app>: app/build/fidelity (FidelityShotsTest, con NIMBEAT_SHOTS=1).
  - Toma de docs/rediseno/fidelidad/referencias/ cada JPG cuyo nombre exista también en las capturas.
  - [prefijo] filtra, por ejemplo "light-01" o "dark-".
Además escribe <salida>/indice.md con las parejas que faltan.
"""
import sys, os, glob
from PIL import Image

REF = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'referencias')
app_dir, out = sys.argv[1], sys.argv[2]
pre = sys.argv[3] if len(sys.argv) > 3 else ''
os.makedirs(out, exist_ok=True)
hechas, faltan = [], []
for ref in sorted(glob.glob(os.path.join(REF, pre + '*.jpg'))):
    name = os.path.basename(ref)[:-4]
    cap = os.path.join(app_dir, name + '.png')
    if not os.path.exists(cap):
        faltan.append(name); continue
    a = Image.open(ref).convert('RGB'); b = Image.open(cap).convert('RGB')
    h = 900
    a = a.resize((round(a.width * h / a.height), h)); b = b.resize((round(b.width * h / b.height), h))
    w = Image.new('RGB', (a.width + b.width + 16, h), '#888888')
    w.paste(a, (0, 0)); w.paste(b, (a.width + 16, 0))
    w.save(os.path.join(out, name + '.jpg'), quality=80); hechas.append(name)
with open(os.path.join(out, 'indice.md'), 'w') as f:
    f.write('# Láminas\n\nIzquierda: prototipo. Derecha: app.\n\n')
    f.writelines(f'- ![{n}]({n}.jpg)\n' for n in hechas)
    if faltan: f.write('\n## Sin captura de la app\n\n' + ''.join(f'- {n}\n' for n in faltan))
print(len(hechas), 'láminas;', len(faltan), 'sin captura')
