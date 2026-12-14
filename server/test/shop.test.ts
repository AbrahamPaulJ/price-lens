// Corner Cafe: the reference check, the paid check against stubbed Solana answers, and the front page.
import assert from "node:assert/strict";
import { test } from "node:test";
import { FIAT } from "../src/api.ts";
import { base58, checkPaid, EXAMPLES, isReference, newReference, paidRoute, payLink, SHOP, unbase58, type Rpc } from "../src/shop.ts";
import worker from "../src/worker.ts";

const REF = newReference(), PAYER = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM", OTHER = "7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", SIG = "5aJLarA8P5e21CYZqdSoCuLk86vRpTps9bvKkbdZ4yPBLriWyjoi3HUgQqHqCf4d2wpQ6RVGNdB7j9YXLr4b9ntk";
// Shapes as Solana's RPC answers them (jsonParsed, trimmed).
const sigs = (over: object = {}) => [{ signature: SIG, err: null, confirmationStatus: "confirmed", ...over }];
const tx = (to: string, lamports: number, err: unknown = null, inner = false) => {
  const ix = { program: "system", programId: "11111111111111111111111111111111", parsed: { type: "transfer", info: { source: PAYER, destination: to, lamports } } };
  return { meta: { err, innerInstructions: inner ? [{ index: 0, instructions: [ix] }] : [] }, transaction: { message: { instructions: inner ? [] : [ix] } } };
};
const stub = (signatures: unknown, transaction: unknown, calls: string[] = []): Rpc => async (method, params) => {
  calls.push(method);
  if (method === "getSignaturesForAddress") { assert.equal(params[0], REF); assert.equal((params[1] as any).limit, 5); return signatures; }
  if (method === "getTransaction") { assert.equal((params[1] as any).encoding, "jsonParsed"); assert.equal((params[1] as any).maxSupportedTransactionVersion, 0); return transaction; }
  throw new Error("unexpected " + method);
};

test("references: 32 bytes of base58 only", () => {
  assert.equal(REF, base58(unbase58(REF)!));
  assert.equal(unbase58(REF)!.length, 32);
  for (let i = 0; i < 50; i++) assert.ok(isReference(newReference()));
  assert.ok(isReference("11111111111111111111111111111111")); // 32 zero bytes
  assert.ok(isReference(SHOP));
  for (const bad of ["", "abc", "0" + REF.slice(1), REF.slice(0, -1) + "l", "I".repeat(44), SIG, "1".repeat(31), "<script>"]) assert.equal(isReference(bad), false, bad);
  assert.ok(payLink(REF).startsWith(`solana:${SHOP}?amount=0.001&reference=${REF}&label=Corner%20Cafe`));
});

test("paid: a confirmed transfer of 0.001 SOL to the shop", async () => {
  assert.deepEqual(await checkPaid(stub(sigs(), tx(SHOP, 1_000_000)), REF), { paid: true, signature: SIG, lamports: 1_000_000, from: PAYER });
  assert.equal((await checkPaid(stub(sigs({ confirmationStatus: "finalized" }), tx(SHOP, 2_000_000, null, true)), REF)).paid, true);
});

test("not paid: too little, wrong payee, failed, unconfirmed, not found", async () => {
  assert.deepEqual(await checkPaid(stub(sigs(), tx(SHOP, 999_999)), REF), { paid: false });
  assert.deepEqual(await checkPaid(stub(sigs(), tx(OTHER, 5_000_000)), REF), { paid: false });
  assert.deepEqual(await checkPaid(stub(sigs(), tx(SHOP, 1_000_000, { InstructionError: [0, "Custom"] })), REF), { paid: false });
  const calls: string[] = [];
  assert.deepEqual(await checkPaid(stub(sigs({ err: { InstructionError: [0, "Custom"] } }), tx(SHOP, 1_000_000), calls), REF), { paid: false });
  assert.deepEqual(await checkPaid(stub(sigs({ confirmationStatus: "processed" }), tx(SHOP, 1_000_000), calls), REF), { paid: false });
  assert.deepEqual(calls, ["getSignaturesForAddress", "getSignaturesForAddress"]); // a failed or unconfirmed signature is never fetched
  assert.deepEqual(await checkPaid(stub([], null), REF), { paid: false });
  assert.deepEqual(await checkPaid(stub(sigs(), null), REF), { paid: false });
});

test("/api/paid: 400 on a bad reference, paid kept 10 minutes, unpaid 2 seconds, Solana down is a 502", async () => {
  const kept = new Map<string, [string, number]>(), cache = { get: async (k: string) => kept.get(k)?.[0] ?? null, put: async (k: string, v: string, s: number) => { kept.set(k, [v, s]); } };
  const call = async (ref: string, rpc: Rpc) => { const r = await paidRoute(new URL(`http://x/api/paid?reference=${encodeURIComponent(ref)}`), rpc, cache); return { status: r.status, body: await r.json() }; };
  const never: Rpc = async () => { throw new Error("must not be asked"); };
  assert.equal((await call("nope", never)).status, 400);
  assert.equal((await call(SIG, never)).status, 400);
  const unpaid = newReference();
  assert.deepEqual((await call(unpaid, async (m) => (m === "getSignaturesForAddress" ? [] : null))).body, { paid: false });
  assert.equal(kept.get("paid:" + unpaid)?.[1], 2);
  const r = await call(REF, stub(sigs(), tx(SHOP, 1_000_000)));
  assert.equal(r.status, 200); assert.equal(r.body.paid, true); assert.equal(kept.get("paid:" + REF)?.[1], 600);
  assert.equal((await call(REF, never)).body.signature, SIG); // from the cache
  const down = newReference();
  const blocked = await call(down, async () => { throw new Error("Solana answered 403"); });
  assert.equal(blocked.status, 502); assert.equal(blocked.body.direct, true); // the page then checks from the browser
  assert.equal(kept.has("paid:" + down), false);
});

test("/ is an HTML page with a fresh QR code, the app link and CoinGecko's credit", async () => {
  const get = async () => { const r = await worker.fetch(new Request("http://x/"), { COINGECKO_API_KEY: "" }); return { r, html: await r.text() }; };
  const { r, html } = await get(), again = (await get()).html;
  assert.equal(r.status, 200);
  assert.match(r.headers.get("content-type") ?? "", /^text\/html/);
  assert.equal(r.headers.get("cache-control"), "no-store");
  assert.match(html, /^<!DOCTYPE html>/);
  assert.match(html, /<svg [^>]*viewBox="0 0 (\d+) \1"[^>]*>.*<path fill="#000" d="M[\d hvzM-]+"/s);
  const ref = html.match(/reference=([1-9A-HJ-NP-Za-km-z]+)&/)?.[1] ?? "";
  assert.ok(isReference(ref));
  assert.notEqual(ref, again.match(/reference=([1-9A-HJ-NP-Za-km-z]+)&/)?.[1]); // a new code for each visit
  for (const s of ["https://github.com/AbrahamPaulJ/price-lens/releases/latest", 'href="/privacy"', "Powered by", "https://www.coingecko.com/en/api", "Corner Cafe, a test shop", "Get test SOL", "/api/paid?reference=", "tap <b>Scan a price or a pay code</b>", "Scan this code with Price Lens"]) assert.ok(html.includes(s), s);
  assert.equal(/<script[^>]+src=|<link[^>]+href=(?!"\/favicon\.png")|@import|url\(/i.test(html), false); // nothing loaded from elsewhere (the icon is our own)
  const icon = await worker.fetch(new Request("http://x/favicon.png"), { COINGECKO_API_KEY: "" });
  assert.equal(icon.headers.get("content-type"), "image/png");
  assert.deepEqual([...new Uint8Array(await icon.arrayBuffer()).slice(0, 4)], [0x89, 0x50, 0x4e, 0x47]); // a real PNG
  assert.equal(html.includes("\u2014"), false);
  const terms = await worker.fetch(new Request("http://x/terms"), { COINGECKO_API_KEY: "" }), text = await terms.text();
  assert.match(terms.headers.get("content-type") ?? "", /^text\/plain/);
  for (const s of ["terms of use", "never holds your money or your keys", "up to US$50 a payment", "MIT licence", "Powered by Coingecko API"]) assert.ok(text.includes(s), s);
  assert.ok(html.includes('href="/terms"') && !text.includes("\u2014"));
  for (const s of ["Corner Cafe menu", "<b>$6.50</b>", "<b>A$5.20</b>", "<b>\u20ac12,90</b>", "<b>\u00a51,200</b>", "Made-up prices"]) assert.ok(html.includes(s), s); // prices for the camera, beside the code
  assert.equal(html.includes("Pay a code"), false); // a button the app no longer has (2.0 has one camera for prices and codes)
});

test("/api/cafe hands the app a fresh Corner Cafe code: the page's own link, a new reference each time", async () => {
  const get = async () => { const r = await worker.fetch(new Request("http://x/api/cafe"), { COINGECKO_API_KEY: "" }); return { r, d: (await r.json()) as any }; };
  const { r, d } = await get(), again = (await get()).d;
  assert.equal(r.status, 200);
  assert.match(r.headers.get("content-type") ?? "", /^application\/json/);
  assert.equal(r.headers.get("cache-control"), "no-store");
  assert.ok(isReference(d.reference));
  assert.notEqual(d.reference, again.reference);
  assert.equal(d.link, payLink(d.reference)); // exactly what the front page's QR code holds
  assert.match(d.link, new RegExp(`^solana:${SHOP}\\?amount=0\\.001&reference=${d.reference}&label=Corner%20Cafe&`));
  assert.deepEqual({ shop: d.shop, label: d.label, lamports: d.lamports, network: d.network }, { shop: SHOP, label: "Corner Cafe", lamports: 1_000_000, network: "devnet" });
  assert.match(d.note, /demo shop wallet the Price Lens team holds/);
  // The reference it hands out is one /api/paid accepts, so the app (or the page) can ask whether it was paid.
  const paid = await paidRoute(new URL("http://x/api/paid?reference=" + d.reference), async () => [], { get: async () => null, put: async () => {} });
  assert.deepEqual(await paid.json(), { paid: false });
});

test("/ explains itself: the price box, one-tap examples that CoinGecko can price, and a script that parses", async () => {
  const html = await (await worker.fetch(new Request("http://x/"), { COINGECKO_API_KEY: "" })).text();
  for (const s of ['id="tryform"', 'id="amount"', 'placeholder="e.g. 4.50"', 'id="cur"', "/api/prices", "Solana's test network", "No Android phone?"]) assert.ok(html.includes(s), s);
  assert.ok(EXAMPLES.length >= 3);
  for (const e of EXAMPLES) {
    assert.ok(FIAT.includes(e.cur), e.cur); // the box can only show money /api/prices returns
    assert.ok(Number(e.amount) > 0, e.amount);
    assert.ok(html.includes(`data-amount="${e.amount}" data-cur="${e.cur}"`), e.label);
  }
  for (const c of FIAT) assert.ok(html.includes(`<option value="${c}"`), c);
  const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
  assert.equal(scripts.length, 1);
  assert.doesNotThrow(() => new Function(scripts[0])); // compiles; a bad escape in the template would break the whole page
});

test("the page's own check, used when devnet refuses the server, gives the same answers", async () => {
  const html = await (await worker.fetch(new Request("http://x/"), { COINGECKO_API_KEY: "" })).text();
  const src = html.match(/var check=\(([\s\S]*?)\);\n\/\/ end check/)?.[1] ?? "";
  assert.ok(src.startsWith("async function checkPaid("));
  const check = new Function("return (" + src + ")")();
  const cases: [Rpc, boolean][] = [[stub(sigs(), tx(SHOP, 1_000_000)), true], [stub(sigs(), tx(SHOP, 2_000_000, null, true)), true], [stub(sigs(), tx(SHOP, 999_999)), false],
    [stub(sigs(), tx(OTHER, 5_000_000)), false], [stub(sigs(), tx(SHOP, 1_000_000, { InstructionError: [0, "Custom"] })), false], [stub([], null), false]];
  for (const [rpc, paid] of cases) assert.equal((await check(rpc, REF, SHOP, 1_000_000)).paid, paid);
  assert.deepEqual(await check(stub(sigs(), tx(SHOP, 1_000_000)), REF, SHOP, 1_000_000), { paid: true, signature: SIG, lamports: 1_000_000, from: PAYER });
  assert.ok(html.includes('check(rpc,ref,"' + SHOP + '",1000000)'));
});
