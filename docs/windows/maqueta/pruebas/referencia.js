// Capturas de la maqueta para comparar con la app: node docs/windows/maqueta/pruebas/referencia.js <carpeta> [tema] [ancho] [alto] [idioma] [pantallas,separadas]
// Por ejemplo: referencia.js salida dark 1600 900 en inicio,album     Sin pantallas, las del índice completo.
const { chromium } = require("playwright");
const fs = require("fs"), path = require("path");
const [out, theme = "light", w = 1180, h = 780, lang = "es", only] = process.argv.slice(2);
const url = id => `file://${path.resolve(__dirname, "../index.html")}?frozen=1&size=llenar&theme=${theme}&lang=${lang}&demo=ok&profile=audiophile#${id}`;
(async () => {
  fs.mkdirSync(out, { recursive: true });
  const browser = await chromium.launch();
  const shoot = async ids => {
    const page = await browser.newPage({ viewport: { width: +w + 24, height: +h + 24 }, reducedMotion: "reduce" });
    for (const id of ids) {
      await page.goto("about:blank"); await page.goto(url(id)); await page.evaluate(() => document.fonts.ready); await page.waitForTimeout(250);
      await page.locator(await page.evaluate(() => document.querySelector("#win").hidden ? "#shell" : "#win")).screenshot({ path: `${out}/${id}.jpg`, type: "jpeg", quality: 75 });
    }
  };
  const first = await browser.newPage(); await first.goto(url("inicio"));
  const ids = only ? only.split(",") : await first.evaluate(() => SCREENS.flatMap(g => g.slice(1).map(x => x[0])));
  await Promise.all([0, 1, 2].map(n => shoot(ids.filter((_, i) => i % 3 === n))));
  await browser.close();
  console.log(`${ids.length} capturas en ${out}`);
})();
