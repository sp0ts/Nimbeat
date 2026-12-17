"""Renderiza las portadas de prueba del prototipo (COV en prototipo/home/app.js) a PNG de 600 × 600.

Uso, desde la raíz del repositorio:
    python docs/rediseno/fidelidad/herramientas/render-covers.py

Requiere Playwright para Python con Chromium. Las imágenes se escriben como recursos de prueba de
FidelityShotsTest y no forman parte del APK.
"""
from pathlib import Path

from playwright.sync_api import sync_playwright


ROOT = Path(__file__).resolve().parents[4]
PROTOTYPE = ROOT / "docs/rediseno/fidelidad/prototipo/home/app.js"
OUTPUT = ROOT / "app/src/test/resources/fidelity/covers"


def covers_declaration() -> str:
    source = PROTOTYPE.read_text(encoding="utf-8")
    start = source.index("const COV={")
    end = source.index("\nconst svgc=", start)
    return source[start:end].rstrip(";")


def main() -> None:
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch()
        page = browser.new_page(viewport={"width": 600, "height": 600}, device_scale_factor=1)
        page.set_content("<body style='margin:0;background:transparent'><div id='cover'></div></body>")
        svgs = page.evaluate(
            """decl => {
                const COV = (new Function(decl + '; return COV;'))();
                return Object.fromEntries(Object.entries(COV).map(([key, draw]) =>
                    [key, `<svg xmlns="http://www.w3.org/2000/svg" width="600" height="600" viewBox="0 0 100 100" preserveAspectRatio="xMidYMid slice">${draw('c-' + key)}</svg>`]));
            }""",
            covers_declaration(),
        )
        for key, svg in svgs.items():
            page.locator("#cover").evaluate("(el, markup) => el.innerHTML = markup", svg)
            page.locator("#cover").screenshot(path=str(OUTPUT / f"{key}.png"))
            print("portada", key, "->", (OUTPUT / f"{key}.png").relative_to(ROOT))
        browser.close()


if __name__ == "__main__":
    main()
