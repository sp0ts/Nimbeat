#!/usr/bin/env python3
"""Rellena y revisa las líneas del mapa del código (docs/mapa/*.md).

Uso, desde cualquier carpeta del repositorio:
    python3 docs/mapa/lineas.py             escribe la columna «Línea» de todas las tablas
    python3 docs/mapa/lineas.py --revisar   no escribe nada; termina con error si una referencia ya no existe

Una tabla se revisa si su cabecera tiene las columnas «Archivo», «Símbolo» y «Línea»:
  Archivo   el final de la ruta, entre comillas invertidas, con lo justo para que sea único: `ui/AlbumScreen.kt`.
  Símbolo   uno o varios, separados por comas, cada uno entre comillas invertidas:
              `AlbumPage`             una función, clase, objeto, propiedad o valor de un enum
              `NbType.albumTitle`     el miembro de una clase u objeto (en C++, `Engine::seek`)
              `AlbumPage` › `"head"`  el primer texto igual a `"head"` desde el comienzo de AlbumPage
              `<service`              con otros signos que letras, puntos y «::», un texto cualquiera del archivo
  Línea     la escribe este script: el comienzo y el final de cada símbolo, o la línea del texto.

Son errores: un archivo, un símbolo o un texto que no existe, una decisión D-xx que no está en DECISIONS.md y un
enlace roto. Son avisos: una línea atrasada y un archivo de código que el mapa no nombra.
"""
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAP = ROOT / "docs" / "mapa"
CODE = (".kt", ".cpp", ".h", ".cs")
FILE_NAME = re.compile(r"[\w./-]+\.(?:kt|kts|cpp|h|csproj|slnx|cs|mjs|ps1|iss|manifest|xml|py|js|sh|yml|toml|properties|txt|pro)")
KOTLIN = r"\b(?:fun|class|object|interface|val|var|typealias)\s+(?:<[^>]*>\s+)?(?:[\w<>?, *.]+\.)?{name}\b"

CSHARP_TYPE = r"^\s*(?:\w+\s+)*(?:class|struct|record|interface|enum)\s+{name}\b"
CSHARP_MEMBER = r"^\s*(?!return\b|await\b|throw\b|new\b|else\b|using\b)(?:[\w.<>?,\[\]*]+\s+)+{name}\s*(?:<[^>]*>)?\s*(?:\(|\{{|=|;|$)"

CSHARP_TUPLE = r"^\s*(?:public|private|internal|protected)\b[^=;{{}}]*[\s>)?]{name}\s*(?:<[^>]*>)?\("   # el tipo lleva paréntesis


def is_production(path):
    """El código de las apps y del motor, sin las pruebas. El de Windows no tiene la carpeta src/main."""
    return "/src/main/" in path or path.startswith("windows/") and ".Tests/" not in path


class Ambiguous(LookupError):
    """Varios archivos terminan igual: en una tabla hay que decir cuál."""


def tracked_files():
    out = subprocess.run(["git", "ls-files", "--cached", "--others", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True, check=True)
    return [f for f in out.stdout.splitlines() if (ROOT / f).is_file()]


class Code:
    """Los archivos del repositorio y dónde está cada cosa dentro de ellos."""

    def __init__(self):
        self.files = tracked_files()
        self.text = {}

    def lines(self, path):
        if path not in self.text:
            self.text[path] = (ROOT / path).read_text(encoding="utf-8").split("\n")
        return self.text[path]

    def find_file(self, name):
        """La ruta que termina en [name]. Si hay varias, vale la única de producción; si no, es ambiguo."""
        found = [f for f in self.files if f == name or f.endswith("/" + name)]
        if len(found) > 1:
            found = [f for f in found if is_production(f)] or found
        if not found:
            raise LookupError(f"no existe el archivo `{name}`")
        if len(found) > 1:
            raise Ambiguous(f"`{name}` puede ser {' o '.join(found)}: escribe más de la ruta")
        return found[0]

    def find_symbol(self, path, symbol):
        """La línea (desde 0) donde se declara [symbol]."""
        lines = self.lines(path)
        *owners, name = re.split(r"::|\.", symbol)
        start = 0
        if path.endswith((".cpp", ".h")):
            if owners:
                for i, line in enumerate(lines):
                    if re.search(rf"\b{owners[-1]}::~?{name}\s*\(", line) and not line.strip().endswith(";"):
                        return i
                start = self.find_symbol(path, owners[-1]) + 1
            patterns = [rf"^(?:(?:struct|class|union|enum(?: class)?|namespace)\s+|#define\s+|using\s+){name}\b(?!.*;\s*$)",
                        rf"^(?!\s)(?!.*;\s*$)[\w:<>*&,\s\[\]\"]*\b{name}\s*\(",
                        rf"^\s*(?!return\b|if\b|else\b)(?:struct|class|enum(?: class)?|[\w:<>*&,\[\]]+)\s[\w:<>*&,\s\[\]]*?\b{name}\s*[({{;=:]"]
        elif path.endswith(".cs"):
            if owners:
                start = self.find_symbol(path, ".".join(owners)) + 1
            patterns = [p.format(name=name) for p in (CSHARP_TYPE, CSHARP_MEMBER, CSHARP_TUPLE)]
        else:
            if owners:
                start = self.find_symbol(path, ".".join(owners)) + (1 if len(lines) > 1 else 0)
                if re.search(KOTLIN.format(name=name), lines[start - 1]):
                    return start - 1
            # Primero funciones y clases: así un parámetro `val` con el mismo nombre no se confunde con la función.
            declared = KOTLIN.replace("|val|var|typealias", "")
            patterns = [declared.format(name=name), KOTLIN.format(name=name)]
            # Un caso de un enum, en mayúsculas. Con otro nombre sería una llamada, que no prueba que la función exista.
            if re.fullmatch(r"[A-Z][A-Z0-9_]*", name):
                patterns.append(rf"^\s*{name}\b\s*(?:[(,;{{]|$)")
        for pattern in patterns:
            found = [i for i in range(start, len(lines)) if re.search(pattern, lines[i]) and not lines[i].lstrip().startswith(("*", "//", "/*"))]
            if found:
                # Con dueño, el primero después de él. Sin dueño, el menos anidado: una función antes que una variable local.
                return found[0] if owners else min(found, key=lambda i: (indent(lines[i]), i))
        raise LookupError(f"`{symbol}` no está en {path}")

    def end_of(self, path, start):
        """La última línea de lo que se declara en [start], por la sangría."""
        lines = self.lines(path)
        level = indent(lines[start])
        last = start
        for i in range(start + 1, len(lines)):
            line = lines[i]
            text = line.strip()
            if not text:
                continue
            if indent(line) > level or re.match(r"(?:public|private|protected):", text):
                last = i
                continue
            if text[0] in ")}]":
                last = i
                if text[-1] in "{(=,":
                    continue
                if text[0] == ")" and i + 1 < len(lines) and indent(lines[i + 1]) > level and lines[i + 1].strip():
                    continue
                return i
            if text.startswith("{") and i == last + 1:
                last = i
                continue
            return last
        return last

    def locate(self, path, symbol, anchor):
        """El texto de la columna «Línea» para una referencia."""
        lines = self.lines(path)
        if path.endswith(CODE) and re.fullmatch(r"[\w.:]+", symbol):
            start = self.find_symbol(path, symbol)
            end = self.end_of(path, start)
        else:
            start = find_text(lines, symbol, 0, len(lines), path)
            end = start
        if anchor:
            return str(find_text(lines, anchor, start, len(lines), f"{path} desde `{symbol}`") + 1)
        return str(start + 1) if end == start else f"{start + 1}-{end + 1}"


def indent(line):
    return len(line) - len(line.lstrip())


def find_text(lines, text, start, end, where):
    for i in range(start, end):
        if text in lines[i]:
            return i
    raise LookupError(f"el texto `{text}` no está en {where}")


def cells(row):
    return [c.strip() for c in re.split(r"(?<!\\)\|", row.strip().strip("|"))]


def references(cell):
    """Las parejas (símbolo, texto o None) de una celda."""
    refs = []
    end = 0
    for m in re.finditer(r"`([^`]+)`", cell):
        value = m.group(1).replace("\\|", "|")
        if "›" in cell[end:m.start()] and refs:
            refs[-1] = (refs[-1][0], value)
        else:
            refs.append((value, None))
        end = m.end()
    return refs


class Report:
    def __init__(self):
        self.errors = 0

    def error(self, doc, line, text):
        self.errors += 1
        self.write("error", doc, line, text)

    def warn(self, doc, line, text):
        self.write("warning", doc, line, text)

    @staticmethod
    def write(kind, doc, line, text):
        where = doc.relative_to(ROOT)
        if os.environ.get("GITHUB_ACTIONS"):
            print(f"::{kind} file={where},line={line}::{text}")
        else:
            print(f"{'ERROR' if kind == 'error' else 'aviso'}  {where}:{line}  {text}")


def main():
    check = "--revisar" in sys.argv[1:]
    code = Code()
    report = Report()
    decisions = set(re.findall(r"^\| (D-\d+) \|", (ROOT / "docs" / "DECISIONS.md").read_text(encoding="utf-8"), re.M))
    named = set()
    count = 0
    for doc in sorted(MAP.glob("*.md")):
        rows = doc.read_text(encoding="utf-8").split("\n")
        columns = None
        for n, row in enumerate(rows):
            for d in re.findall(r"\bD-\d+\b", row):
                if d not in decisions:
                    report.error(doc, n + 1, f"{d} no está en DECISIONS.md")
            for link in re.findall(r"\]\(([^)#\s]+)(?:#[^)]*)?\)", row):
                if "://" not in link and not (doc.parent / link).exists():
                    report.error(doc, n + 1, f"el enlace {link} no lleva a ningún archivo")
            for name in re.findall(r"`([^`]+)`", row):
                if FILE_NAME.fullmatch(name):
                    try:
                        named.add(code.find_file(name))
                    except Ambiguous:
                        pass   # en un texto vale nombrarlo así
                    except LookupError as e:
                        report.error(doc, n + 1, str(e))
            if not row.startswith("|"):
                columns = None
                continue
            values = cells(row)
            if {"Archivo", "Símbolo", "Línea"} <= set(values):
                columns = {name: i for i, name in enumerate(values)}
                continue
            if columns is None or set(row) <= set("|-: "):
                continue
            file_cell = re.search(r"`([^`]+)`", values[columns["Archivo"]])
            if not file_cell:
                report.error(doc, n + 1, "la fila no dice el archivo entre comillas invertidas")
                continue
            try:
                path = code.find_file(file_cell.group(1))
            except Ambiguous as e:
                report.error(doc, n + 1, str(e))
                continue
            except LookupError:
                continue   # ya se avisó arriba
            found = []
            for symbol, anchor in references(values[columns["Símbolo"]]):
                count += 1
                try:
                    found.append(code.locate(path, symbol, anchor))
                except LookupError as e:
                    report.error(doc, n + 1, str(e))
                    found.append("?")
            line = ", ".join(found)
            if line != values[columns["Línea"]]:
                if check:
                    report.warn(doc, n + 1, f"línea atrasada: dice «{values[columns['Línea']]}» y es «{line}»")
                values[columns["Línea"]] = line
                rows[n] = "| " + " | ".join(values) + " |"
        if not check:
            doc.write_text("\n".join(rows), encoding="utf-8")
    for f in code.files:
        if f.endswith(CODE) and is_production(f) and f not in named:
            report.warn(MAP / "README.md", 1, f"el mapa no nombra {f}")
    print(f"{count} referencias, {report.errors} errores.")
    if check and report.errors:
        print("Corrige el mapa y corre: python3 docs/mapa/lineas.py")
    return 1 if report.errors else 0


if __name__ == "__main__":
    sys.exit(main())
