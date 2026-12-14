// Holds README.md to the code: run from the repo root with `node scripts/check-readme.mjs`.
// It fails when a number on the page no longer matches the files it comes from, when a linked file is missing,
// or when a line that was only ever a draft stand-in has slipped in.
import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";

const read = (p) => readFileSync(p, "utf8");
const walk = (d) => readdirSync(d).flatMap((f) => { const p = join(d, f); return statSync(p).isDirectory() ? walk(p) : [p]; });
const readme = read("README.md");
const bad = [];
const check = (ok, what) => { console.log((ok ? "ok   " : "FAIL ") + what); if (!ok) bad.push(what); };
const near = (i, before, after) => readme.slice(Math.max(0, i - before), i + after);

// 1. The unit test line: "**N unit tests pass** (A app, S server".
const line = readme.match(/\*\*(\d+) unit tests pass\*\* \((\d+) app, (\d+) server/);
check(!!line, "README has a unit test line");
if (line) {
  const [total, app, server] = line.slice(1).map(Number);
  const count = (dir, end, mark) => walk(dir).filter((p) => p.endsWith(end)).reduce((n, p) => n + (read(p).match(mark) || []).length, 0);
  const appTests = count("price-lens/app/src/test", ".kt", /^\s*@Test\b/gm);
  const serverTests = count("server/test", ".test.ts", /^test\(/gm);
  check(app === appTests, `app tests: README says ${app}, the test files hold ${appTests}`);
  check(server === serverTests, `server tests: README says ${server}, the test files hold ${serverTests}`);
  check(total === app + server, `total: README says ${total}, and ${app} + ${server} = ${app + server}`);
  // After `./gradlew testDebugUnitTest` the reports say how many really ran and whether any failed.
  const reports = "price-lens/app/build/test-results/testDebugUnitTest";
  if (existsSync(reports)) {
    let ran = 0, failed = 0;
    for (const f of readdirSync(reports).filter((f) => f.endsWith(".xml"))) {
      const head = read(join(reports, f)).match(/<testsuite [^>]*>/)?.[0] ?? "";
      const n = (k) => Number(head.match(new RegExp(` ${k}="(\\d+)"`))?.[1] ?? 0);
      ran += n("tests") - n("skipped"); failed += n("failures") + n("errors");
    }
    check(ran === app && failed === 0, `Gradle's reports: ${ran} app tests ran, ${failed} failed (README says ${app})`);
  } else console.log("note the app tests have not been run here (no Gradle reports), so only their count was checked");
}

// 2. Numbers that come from one line of code each.
const fiat = read("server/src/api.ts").match(/export const FIAT = \[([^\]]*)\]/)?.[1].split(",").filter((x) => x.trim()).length;
for (const m of readme.matchAll(/\b(\d+) (`vs_currencies`|currencies)/g)) check(Number(m[1]) === fiat, `"${m[0]}": the server lists ${fiat}`);
const gift = Number(read("server/src/tap.ts").match(/export const GIFT = ([\d_]+)/)?.[1].replaceAll("_", "")) / 1e9;
for (const m of readme.matchAll(/(\d+\.\d+) (devnet|test) SOL/g)) if (/\btap\b|Get test SOL/.test(near(m.index, 120, 120)) && !/code|split|share/i.test(near(m.index, 60, 0)))
  check(Number(m[1]) === gift, `"${m[0]}": the tap gives ${gift}`);
const cap = Number(read("price-lens/app/src/main/java/com/price_lens/MainViewModel.kt").match(/const val REAL_LIMIT_USD = ([\d.]+)/)?.[1]);
for (const m of readme.matchAll(/US\$(\d+) a payment|capped at US\$(\d+)|over US\$(\d+)/g)) check(Number(m[1] ?? m[2] ?? m[3]) === cap, `"${m[0]}": the app's cap is US$${cap}`);
check(readme.includes("Corner Cafe") && read("server/src/shop.ts").includes("label=Corner%20Cafe"), "Corner Cafe is the test shop's label in the server");

// 3. Every file the page links, shows or names exists.
for (const m of readme.matchAll(/\]\((?!https?:|#)([^)\s]+)\)/g)) check(existsSync(m[1]), `linked file ${m[1]}`);
for (const m of readme.matchAll(/`((?:research|server|store|scripts|price-lens|docs)\/[\w./-]+\.\w+)`/g)) check(existsSync(m[1]), `named file ${m[1]}`);
for (const m of readme.matchAll(/`(\w+\.kt)`/g)) check(existsSync("price-lens/app/src/main/java/com/price_lens/" + m[1]), `source file ${m[1]}`);
const heads = [...readme.matchAll(/^#+ (.+)$/gm)].map((h) => h[1].toLowerCase().replace(/[^\w\s-]/g, "").trim().replace(/\s+/g, "-"));
for (const m of readme.matchAll(/\]\(#([^)]+)\)/g)) check(heads.includes(m[1]), `section link #${m[1]}`);

// 4. Every transaction link is a well-formed signature.
for (const m of readme.matchAll(/https:\/\/solscan\.io\/tx\/([^)?\s]+)(\?cluster=devnet)?/g)) check(/^[1-9A-HJ-NP-Za-km-z]{86,88}$/.test(m[1]), `transaction link ${m[1].slice(0, 8)}${m[2] ? " (devnet)" : " (mainnet)"}`);

// 5. House rules: no long dash, the credit line's exact wording, nothing from the planning drafts.
for (const f of ["README.md", "store/listing.md", "NOTICE.md"]) if (existsSync(f)) check(!read(f).includes("—"), `${f} has no long dash`);
check(readme.includes("[Powered by Coingecko API](https://www.coingecko.com/en/api)"), "the credit line reads Powered by Coingecko API, linked");
check(!/\{\{|\}\}/.test(readme), "no unfilled {{blank}} is left on the page");
for (const draft of ["dOW_o4Nuc3P", "WUY1U1VB", "RKvPq8wg", "Wtq6sN4x", "fair-price-2026-12-15"]) check(!readme.includes(draft), `no draft stand-in "${draft}"`);

if (bad.length) { console.error(`\n${bad.length} thing(s) on the page do not match the code.`); process.exit(1); }
console.log("\nThe page matches the code.");
