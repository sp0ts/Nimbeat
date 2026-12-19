"""Arma docs/rediseno/fidelidad/laminas/etapa-02/iconos.png: prototipo a la izquierda, app a la derecha.

Uso, desde la raíz del repositorio, después de `FidelityIconsShotTest` con NIMBEAT_SHOTS=1:
    python docs/rediseno/fidelidad/herramientas/laminas-iconos.py

La hoja izquierda se renderiza desde iconos.json (Playwright/Chromium). La derecha es la captura real de la app.
Las celdas de los 18 iconos propios quedan marcadas como «sin par» a la izquierda: se aprueban en la hoja derecha.
"""
from pathlib import Path
import json
import tempfile

from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright


ROOT = Path(__file__).resolve().parents[4]
ICONS = ROOT / "docs/rediseno/fidelidad/iconos.json"
APP = ROOT / "app/build/fidelity-icons/app-icons.png"
OUT = ROOT / "docs/rediseno/fidelidad/laminas/etapa-02/iconos.png"
APP_ONLY = 18


def font(size: int):
    for name in ("segoeuib.ttf", "arialbd.ttf", "DejaVuSans-Bold.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            pass
    return ImageFont.load_default()


def main() -> None:
    if not APP.exists():
        raise SystemExit(f"Falta la captura de la app: {APP}")
    app = Image.open(APP).convert("RGB")
    width, height = 390, round(app.height * 390 / app.width)
    icons = json.loads(ICONS.read_text(encoding="utf-8"))["icons"]

    cells = "".join(
        f"<div class='cell'><svg viewBox='0 0 24 24' width='28' height='28' fill='none' stroke='currentColor' stroke-width='1.8' stroke-linecap='round' stroke-linejoin='round'>{i['svg']}</svg><span>{i['name']}</span></div>"
        for i in icons
    )
    placeholders = "".join("<div class='cell empty'><b>·</b><span>sin par</span></div>" for _ in range(APP_ONLY))
    html = f"""<!doctype html><meta charset='utf-8'><style>
    *{{box-sizing:border-box}} body{{margin:0;width:390px;height:{height}px;background:#F7F4F3;color:#1B1418;font-family:'Segoe UI',Arial,sans-serif}}
    main{{padding:14px 18px;display:flex;flex-direction:column;gap:8px}}
    h1{{font-size:32px;line-height:34px;letter-spacing:-.8px;margin:0;font-weight:800}}
    .sub{{font-size:13px;line-height:18px;font-weight:500;color:#5E5459}}
    h2{{font-size:12px;line-height:16px;letter-spacing:.6px;font-weight:700;color:#5E5459;margin:4px 0 0}}
    .grid{{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:7px 4px}}
    .cell{{height:48px;display:flex;flex-direction:column;align-items:center;color:#1B1418}}
    .cell svg{{width:28px;height:28px;flex:none}}
    .cell span{{font-size:9px;line-height:14px;font-weight:800;letter-spacing:0;color:#5E5459;max-width:100%;white-space:nowrap}}
    .cell.empty{{opacity:.35}} .cell.empty b{{height:28px;font-size:20px;line-height:24px;font-weight:400}}
    .spacer{{height:2px;flex:none}}
    </style><main><h1>Iconos</h1><div class='sub'>F2 · 44 del prototipo · 18 propios redibujados</div>
    <h2>DEL PROTOTIPO · 44</h2><div class='grid'>{cells}</div><div class='spacer'></div>
    <h2>PROPIOS DE LA APP · 18</h2><div class='grid'>{placeholders}</div></main>"""

    with tempfile.TemporaryDirectory() as tmp, sync_playwright() as pw:
        browser = pw.chromium.launch()
        page = browser.new_page(viewport={"width": width, "height": height}, device_scale_factor=app.width / width)
        page.set_content(html)
        reference_path = Path(tmp) / "referencia.png"
        page.screenshot(path=str(reference_path), full_page=False)
        browser.close()
        ref = Image.open(reference_path).convert("RGB")
        if ref.size != app.size:
            ref = ref.resize(app.size)
        top, gap = 52, 22
        out = Image.new("RGB", (app.width * 2 + gap * 3, app.height + top + 18), "#8A8088")
        out.paste(ref, (gap, top))
        out.paste(app, (app.width + gap * 2, top))
        draw = ImageDraw.Draw(out)
        draw.rectangle((0, 0, out.width, top), fill="#211820")
        draw.text((gap, 10), "PROTOTIPO · iconos.json", fill="#F5EEF2", font=font(27))
        draw.text((app.width + gap * 2, 10), "APP · LineIcons + FidelityAppIcons", fill="#F5EEF2", font=font(27))
        OUT.parent.mkdir(parents=True, exist_ok=True)
        out.save(OUT, format="PNG", optimize=True)
        print(OUT.relative_to(ROOT), out.size)


if __name__ == "__main__":
    main()
