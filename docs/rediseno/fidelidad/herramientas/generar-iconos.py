"""Genera FidelityIconVectors.kt desde docs/rediseno/fidelidad/iconos.json.

Uso, desde la raíz del repositorio:
    python docs/rediseno/fidelidad/herramientas/generar-iconos.py

Conserva el orden de los nodos SVG (path, circle, rect), el ancho 1,8 por defecto y los dos casos con relleno o
trazo 3 del prototipo. Los circle/rect se convierten a datos de path equivalentes porque ImageVector no los tiene.
"""
from pathlib import Path
import json
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / "docs/rediseno/fidelidad/iconos.json"
OUTPUT = ROOT / "app/src/main/java/app/nimbeat/ui/FidelityIconVectors.kt"
APP_OUTPUT = ROOT / "app/src/main/java/app/nimbeat/ui/FidelityAppIcons.kt"
TEST_COPY = ROOT / "app/src/test/resources/fidelity/iconos.json"


def num(value: str | float) -> str:
    number = float(value)
    return str(int(number)) if number.is_integer() else f"{number:.3f}".rstrip("0").rstrip(".")


def circle_d(cx: str, cy: str, radius: str) -> str:
    cx, cy, r = map(float, (cx, cy, radius))
    return f"M{num(cx - r)} {num(cy)}a{num(r)} {num(r)} 0 1 0 {num(2 * r)} 0a{num(r)} {num(r)} 0 1 0 {num(-2 * r)} 0"


def rect_d(x: str, y: str, width: str, height: str, rx: str) -> str:
    x, y, w, h, rx = map(float, (x, y, width, height, rx))
    r = min(rx, w / 2, h / 2)
    if r <= 0:
        return f"M{num(x)} {num(y)}h{num(w)}v{num(h)}h{num(-w)}Z"
    return (
        f"M{num(x + r)} {num(y)}H{num(x + w - r)}A{num(r)} {num(r)} 0 0 1 {num(x + w)} {num(y + r)}V{num(y + h - r)}"
        f"A{num(r)} {num(r)} 0 0 1 {num(x + w - r)} {num(y + h)}H{num(x + r)}A{num(r)} {num(r)} 0 0 1 {num(x)} {num(y + h - r)}"
        f"V{num(y + r)}A{num(r)} {num(r)} 0 0 1 {num(x + r)} {num(y)}Z"
    )


def main() -> None:
    source = json.loads(SOURCE.read_text(encoding="utf-8"))
    icons = source["icons"]
    out = [
        "package app.nimbeat.ui",
        "",
        "import androidx.compose.ui.graphics.Color",
        "import androidx.compose.ui.graphics.SolidColor",
        "import androidx.compose.ui.graphics.StrokeCap",
        "import androidx.compose.ui.graphics.StrokeJoin",
        "import androidx.compose.ui.graphics.vector.ImageVector",
        "import androidx.compose.ui.graphics.vector.addPathNodes",
        "import androidx.compose.ui.unit.dp",
        "",
        "/** Generado desde docs/rediseno/fidelidad/iconos.json. No editar a mano: usar herramientas/generar-iconos.py. */",
        "internal data class FidelityIconPath(val data: String, val width: Float = 1.8f, val filled: Boolean = false)",
        "",
        "internal object FidelityIconVectors {",
        "    private fun icon(name: String, vararg paths: FidelityIconPath): ImageVector {",
        "        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)",
        "        paths.forEach { p -> b.addPath(addPathNodes(p.data), fill = if (p.filled) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = p.width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }",
        "        return b.build()",
        "    }",
        "",
    ]
    for icon in icons:
        root = ET.fromstring("<svg>" + icon["svg"] + "</svg>")
        parts = []
        for element in root:
            a = element.attrib
            if element.tag == "path":
                data = a["d"]
            elif element.tag == "circle":
                data = circle_d(a["cx"], a["cy"], a["r"])
            elif element.tag == "rect":
                data = rect_d(a["x"], a["y"], a["width"], a["height"], a["rx"])
            else:
                raise ValueError(f"Elemento SVG no contemplado: {element.tag}")
            width = float(a.get("stroke-width", "1.8"))
            args = [json.dumps(data)]
            if abs(width - 1.8) > 1e-9:
                args.append(f"width = {num(width)}f")
            if a.get("fill") == "currentColor":
                args.append("filled = true")
            parts.append("FidelityIconPath(" + ", ".join(args) + ")")
        out.append(f"    val {icon['name']} = icon({json.dumps(icon['name'])}, {', '.join(parts)})")
    out.extend([
        "",
        "    val byName: Map<String, ImageVector> = mapOf(",
        "        " + ", ".join(json.dumps(icon["name"]) + " to " + icon["name"] for icon in icons),
        "    )",
        "}",
        "",
    ])
    OUTPUT.write_text("\n".join(out), encoding="utf-8", newline="\n")

    # Los 18 iconos propios viven en el mismo JSON (appOnly): no son del prototipo, pero así se editan/revisan junto a
    # los otros y esta herramienta mantiene el código a la par. Tidal y Hi-Res son propuestas genéricas revisables.
    app_icons = source.get("appOnly", [])
    app = [
        "package app.nimbeat.ui",
        "",
        "import androidx.compose.ui.graphics.Color",
        "import androidx.compose.ui.graphics.SolidColor",
        "import androidx.compose.ui.graphics.StrokeCap",
        "import androidx.compose.ui.graphics.StrokeJoin",
        "import androidx.compose.ui.graphics.vector.ImageVector",
        "import androidx.compose.ui.graphics.vector.addPathNodes",
        "import androidx.compose.ui.unit.dp",
        "",
        "/** Generado desde appOnly de docs/rediseno/fidelidad/iconos.json. No editar a mano. */",
        "internal object FidelityAppIcons {",
        "    private fun icon(name: String, vararg paths: FidelityIconPath): ImageVector {",
        "        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)",
        "        paths.forEach { p -> b.addPath(addPathNodes(p.data), stroke = SolidColor(Color.Black), strokeLineWidth = p.width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }",
        "        return b.build()",
        "    }",
        "",
    ]
    for icon in app_icons:
        root = ET.fromstring("<svg>" + icon["svg"] + "</svg>")
        parts = []
        for element in root:
            a = element.attrib
            if element.tag == "path":
                data = a["d"]
            elif element.tag == "circle":
                data = circle_d(a["cx"], a["cy"], a["r"])
            elif element.tag == "rect":
                data = rect_d(a["x"], a["y"], a["width"], a["height"], a["rx"])
            else:
                raise ValueError(f"Elemento SVG no contemplado: {element.tag}")
            width = float(a.get("stroke-width", "1.8"))
            args = [json.dumps(data)]
            if abs(width - 1.8) > 1e-9:
                args.append(f"width = {num(width)}f")
            parts.append("FidelityIconPath(" + ", ".join(args) + ")")
        prop = icon["appIcon"][0].lower() + icon["appIcon"][1:]
        app.append(f"    val {prop} = icon({json.dumps(icon['name'])}, {', '.join(parts)})")
    app.extend(["", "    val byName: Map<String, ImageVector> = linkedMapOf("])
    for i, icon in enumerate(app_icons):
        prop = icon["appIcon"][0].lower() + icon["appIcon"][1:]
        comma = "," if i < len(app_icons) - 1 else ""
        app.append(f'        {json.dumps(icon["appIcon"])} to {prop}{comma}')
    app.extend(["    )", "}", ""])
    APP_OUTPUT.write_text("\n".join(app), encoding="utf-8", newline="\n")
    TEST_COPY.parent.mkdir(parents=True, exist_ok=True)
    TEST_COPY.write_text(SOURCE.read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
    print(f"{OUTPUT.relative_to(ROOT)}: {len(icons)} iconos del prototipo; {APP_OUTPUT.relative_to(ROOT)}: {len(app_icons)} propios")


if __name__ == "__main__":
    main()
