#!/usr/bin/env node
// Trae textos a la app de Windows (Nimbeat.Core/Texts). Escribe por la salida las líneas de C# listas para pegar.
//
//   node windows/textos.mjs maqueta             los de la maqueta que todavía no están en la app
//   node windows/textos.mjs android nombre…     esos textos de Android (app/src/main/res/values*/strings.xml), con «teléfono»
//                                               cambiado por «PC»: léelos antes de usarlos
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
const read = file => fs.readFileSync(path.join(root, file), "utf8");
const folder = path.join(root, "windows/Nimbeat.Core/Texts");
const KEYWORDS = new Set(["default", "new", "is", "in", "as", "for", "null", "this", "base", "out", "ref", "string", "object", "params", "checked", "fixed", "lock", "event", "switch", "case", "else", "if", "do", "while", "return", "true", "false", "operator", "public", "using"]);

const have = () => new Set(fs.readdirSync(folder).filter(f => /^Tx.*\.cs$/.test(f)).flatMap(f => [...fs.readFileSync(path.join(folder, f), "utf8").matchAll(/public static string @?(\w+)/g)].map(m => m[1])));
// En C#, «set_x» es el nombre reservado de la propiedad «x».
const member = key => KEYWORDS.has(key) ? "@" + key : key.replace(/^set_/, "settings_");
const quote = s => `"${s.replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\n/g, "\\n")}"`;
const slots = s => Math.max(-1, ...[...s.matchAll(/\{(\d)\}/g)].map(m => +m[1])) + 1;

/** Una línea de C#: propiedad si no lleva datos, función si los lleva. */
function line(key, es, en) {
  const name = member(key), n = Math.max(slots(es), slots(en));
  if (!n) return `    public static string ${name} => T(${quote(es)}, ${quote(en)});`;
  const args = ["a", "b", "c", "d", "e"].slice(0, n);
  return `    public static string ${name}(${args.map(a => "object? " + a).join(", ")}) => F(${quote(es)}, ${quote(en)}, ${args.join(", ")});`;
}
/** Con singular y plural. {0} es la cantidad. */
function plural(key, one, many) {
  const n = Math.max(1, ...[...one, ...many].map(slots)), args = ["b", "c", "d"].slice(0, n - 1);
  return `    public static string ${member(key)}(${["long n", ...args.map(a => "object? " + a)].join(", ")}) => N(${["n", ...[...one, ...many].map(quote), ...args].join(", ")});`;
}

function mockup() {
  const source = read("docs/windows/maqueta/codigo/textos.js"), done = have();
  const TX = new Function(source + ";return TX;")();
  const out = [];
  let section = "";
  // Se recorre el archivo línea por línea para conservar sus títulos.
  for (const row of source.split("\n")) {
    const title = row.match(/^\s*\/\/ (.+)$/);
    if (title) { section = title[1]; out.push("", `    // ${section}`); continue; }
    if (section === "la barra de la maqueta") continue;
    for (const [, key] of row.matchAll(/(?:^|[\s,{])([a-z_]\w*): \[/gi)) {
      if (!TX[key] || key.startsWith("p_") || done.has(key) || done.has(member(key))) continue;   // los nombres de las pantallas de la maqueta no son de la app
      const base = key.match(/^(.*)_([1n])$/), pair = base && TX[base[1] + "_1"] && TX[base[1] + "_n"];
      if (pair) { if (base[2] === "1" && !done.has(base[1] + "_n")) out.push(plural(base[1] + "_n", TX[base[1] + "_1"], TX[base[1] + "_n"])); }
      else out.push(line(key, ...TX[key]));
      done.add(key);
    }
  }
  return out;
}

function android(names) {
  const load = file => {
    const map = {};
    const clean = s => s.replace(/<[^>]+>/g, "").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&amp;/g, "&")
      .replace(/%(\d)\$[sd]/g, (_, n) => `{${n - 1}}`).replace(/%[sd]/g, "{0}").replace(/%%/g, "%")
      .replace(/\\u([0-9a-f]{4})/gi, (_, h) => String.fromCharCode(parseInt(h, 16))).replace(/\\n/g, "\n").replace(/\\(['"@?\\])/g, "$1");
    for (const m of read(file).matchAll(/<string name="(\w+)"[^>]*>([\s\S]*?)<\/string>/g)) map[m[1]] = clean(m[2]);
    for (const m of read(file).matchAll(/<plurals name="(\w+)"[^>]*>([\s\S]*?)<\/plurals>/g)) {
      const q = Object.fromEntries([...m[2].matchAll(/quantity="(\w+)"[^>]*>([\s\S]*?)<\/item>/g)].map(i => [i[1], clean(i[2])]));
      map[m[1]] = [q.one ?? q.other, q.other];
    }
    return map;
  };
  const es = load("app/src/main/res/values-es/strings.xml"), en = load("app/src/main/res/values/strings.xml"), out = [];
  const spanish = s => s.replace(/"([^"]*)"/g, "«$1»").replace(/\bteléfono\b/g, "PC"), english = s => s.replace(/"([^"]*)"/g, "“$1”").replace(/\bphone\b/g, "PC").replace(/\bPhone\b/g, "PC");
  for (const key of names) {
    if (!es[key] || !en[key]) { console.error("No está en Android: " + key); process.exitCode = 1; continue; }
    out.push(Array.isArray(es[key]) ? plural(key, [spanish(es[key][0]), english(en[key][0])], [spanish(es[key][1]), english(en[key][1])]) : line(key, spanish(es[key]), english(en[key])));
  }
  return out;
}

const [what, ...names] = process.argv.slice(2);
if (what === "maqueta") console.log(mockup().join("\n"));
else if (what === "android" && names.length) console.log(android(names).join("\n"));
else { console.error("Uso: node windows/textos.mjs maqueta | android nombre…"); process.exitCode = 1; }
