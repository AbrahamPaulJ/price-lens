// Corner Cafe, a test shop on the site: a fresh devnet Solana Pay code per visit, and a check on Solana that it was paid.
// The payee is a demo shop wallet the Price Lens team holds; devnet money is play money.
import qrcode from "qrcode-generator";

export const SHOP = "EetaVutrfKEXeY9zoxinmLjTL1uyBLQXm1bEQKohx1Cb";
export const PRICE = 1_000_000; // 0.001 SOL in lamports
export const DEVNET = "https://api.devnet.solana.com";
const A58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

export function base58(b: Uint8Array): string {
  let n = 0n; for (const x of b) n = n * 256n + BigInt(x);
  let s = ""; while (n > 0n) { s = A58[Number(n % 58n)] + s; n /= 58n; }
  for (const x of b) { if (x !== 0) break; s = "1" + s; }
  return s;
}
/** The bytes of a base58 string, or null when it is not base58. */
export function unbase58(s: string): Uint8Array | null {
  let n = 0n; for (const c of s) { const i = A58.indexOf(c); if (i < 0) return null; n = n * 58n + BigInt(i); }
  const b: number[] = []; while (n > 0n) { b.unshift(Number(n & 255n)); n >>= 8n; }
  for (const c of s) { if (c !== "1") break; b.unshift(0); }
  return new Uint8Array(b);
}
/** A Solana Pay reference: 32 bytes, written in base58. */
export const isReference = (s: string) => s.length >= 32 && s.length <= 44 && unbase58(s)?.length === 32;
export const newReference = () => base58(crypto.getRandomValues(new Uint8Array(32)));
export const payLink = (reference: string) =>
  `solana:${SHOP}?amount=0.001&reference=${reference}&label=Corner%20Cafe&message=Test%20espresso&memo=Price%20Lens%20site`;

/** One Solana JSON-RPC call. */
export type Rpc = (method: string, params: unknown[]) => Promise<any>;
export const rpcClient = (endpoint: string): Rpc => async (method, params) => {
  const r = await fetch(endpoint, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }) });
  if (!r.ok) throw new Error(`Solana answered ${r.status}: ${(await r.text()).slice(0, 200)}`);
  const d: any = await r.json();
  if (d.error) throw new Error(`Solana error ${d.error.code}`);
  return d.result;
};

export type Paid = { paid: true; signature: string; lamports: number; from: string } | { paid: false };

/** Was the code with this reference paid? Only a transaction that succeeded, is confirmed or finalized,
 *  and moves at least 0.001 SOL to the shop counts. The page runs this same function in the browser when Solana's
 *  public devnet service refuses the server (it blocks Cloudflare Workers), so it uses nothing but its arguments. */
export async function checkPaid(rpc: Rpc, reference: string, shop: string = SHOP, price: number = PRICE): Promise<Paid> {
  const sigs: any[] = (await rpc("getSignaturesForAddress", [reference, { limit: 5, commitment: "confirmed" }])) || [];
  for (const s of sigs) {
    if (!s || s.err != null || !["confirmed", "finalized"].includes(s.confirmationStatus)) continue;
    const tx = await rpc("getTransaction", [s.signature, { encoding: "jsonParsed", maxSupportedTransactionVersion: 0, commitment: "confirmed" }]);
    if (!tx || !tx.meta || tx.meta.err != null) continue;
    // System transfers to the shop, top level and inside other programs' calls.
    const all: any[] = ((tx.transaction && tx.transaction.message && tx.transaction.message.instructions) || [])
      .concat(...(tx.meta.innerInstructions || []).map((x: any) => x.instructions || []));
    let lamports = 0, from = "";
    for (const i of all) {
      const info = i && i.parsed && i.parsed.info;
      if (!info || i.program !== "system" || !["transfer", "transferWithSeed"].includes(i.parsed.type) || info.destination !== shop) continue;
      lamports += Number(info.lamports) || 0;
      if (!from) from = String(info.source || "");
    }
    if (lamports >= price) return { paid: true, signature: s.signature, lamports, from };
  }
  return { paid: false };
}

type Cache = { get(k: string): Promise<string | null>; put(k: string, v: string, seconds: number): Promise<void> };
/** GET /api/paid?reference=...: a paid answer is kept 10 minutes, an unpaid one 2 seconds. */
export async function paidRoute(url: URL, rpc: Rpc, cache: Cache): Promise<Response> {
  const send = (d: unknown, status = 200) => new Response(JSON.stringify(d), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
  const ref = url.searchParams.get("reference") ?? "";
  if (!isReference(ref)) return send({ error: "That isn't a payment reference." }, 400);
  const k = "paid:" + ref, kept = await cache.get(k);
  if (kept) return send(JSON.parse(kept));
  try {
    const d = await checkPaid(rpc, ref);
    await cache.put(k, JSON.stringify(d), d.paid ? 600 : 2);
    return send(d);
  } catch (e) {
    console.error(String(e));
    // The page then asks Solana devnet itself, from the browser, with the same check.
    return send({ error: "Solana devnet didn't answer the server.", direct: true }, 502);
  }
}

/** The code as an SVG: dark squares on white, with a 4-square quiet zone, at any size. */
export function qrSvg(text: string): string {
  const q = qrcode(0, "M"); q.addData(text, "Byte"); q.make();
  const n = q.getModuleCount(), m = 4, w = n + 2 * m;
  let d = "";
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) if (q.isDark(r, c)) d += `M${c + m} ${r + m}h1v1h-1z`;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${w} ${w}" shape-rendering="crispEdges" role="img" aria-label="Solana Pay code for Corner Cafe"><rect width="${w}" height="${w}" fill="#fff"/><path fill="#000" d="${d}"/></svg>`;
}

const esc = (s: string) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

/** The site's front page, with a fresh test-shop code. */
export function page(reference: string): string {
  const link = payLink(reference);
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>Price Lens: see any price in crypto, then pay</title>
<meta name="description" content="Price Lens is an Android app: point the camera at a price, see it in SOL or USDC at CoinGecko's live price, and pay a Solana Pay code from your wallet.">
<style>
:root{--bg:#f6f5f2;--card:#fff;--ink:#1b1b1f;--soft:#5d5d66;--line:#e2e0da;--accent:#5b3fd6;--ok:#137a3e;--okbg:#e6f5ec}
@media (prefers-color-scheme:dark){:root{--bg:#121216;--card:#1c1c22;--ink:#eeeef2;--soft:#a3a3ad;--line:#2e2e36;--accent:#a996ff;--ok:#5fd08e;--okbg:#16301f}}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
main{max-width:1280px;margin:0 auto;padding:28px 24px 48px}
h1{font-size:2rem;margin:0 0 6px;letter-spacing:-.01em}
h2{font-size:1.3rem;margin:0 0 4px}
p{margin:0 0 10px}
a{color:var(--accent)}
.lead p{font-size:1.08rem;margin:0 0 4px}
.actions{display:flex;flex-wrap:wrap;gap:10px 18px;align-items:center;margin:18px 0 28px}
.btn{display:inline-block;background:var(--accent);color:#fff;text-decoration:none;font-weight:600;padding:10px 18px;border-radius:10px;border:0;font-size:1rem;cursor:pointer}
@media (prefers-color-scheme:dark){.btn{color:#121216}}
.btn.ghost{background:transparent;color:var(--accent);border:1px solid var(--line)}
.small{font-size:.9rem;color:var(--soft)}
.shop{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:22px;display:grid;grid-template-columns:minmax(0,300px) minmax(0,1fr);gap:24px;align-items:start}
@media (max-width:700px){.shop{grid-template-columns:1fr}.qr{max-width:320px;margin:0 auto}}
.qr{background:#fff;border-radius:12px;padding:6px;width:100%}
.qr svg{display:block;width:100%;height:auto}
ol{padding-left:1.2em;margin:8px 0 14px}
li{margin:0 0 6px}
.code{display:flex;gap:8px;align-items:stretch;margin:10px 0}
.code code{flex:1;min-width:0;overflow-wrap:anywhere;font:12.5px/1.45 ui-monospace,Consolas,monospace;background:var(--bg);border:1px solid var(--line);border-radius:8px;padding:8px}
.status{border-radius:10px;padding:10px 14px;background:var(--bg);border:1px solid var(--line);margin-top:6px}
.status.paid{background:var(--okbg);border-color:var(--ok)}
.status.paid strong{color:var(--ok)}
.dot{display:inline-block;width:9px;height:9px;border-radius:50%;background:var(--accent);margin-right:8px;animation:p 1.4s infinite}
@keyframes p{50%{opacity:.25}}
footer{margin-top:28px}
</style>
</head>
<body>
<main>
<header class="lead">
<h1>Price Lens</h1>
<p>Point your phone's camera at any price, in any of 44 currencies.</p>
<p>See what it costs in SOL, USDC or the coins in your wallet, at CoinGecko's live price.</p>
<p>Then pay a person or a shop's Solana Pay code, signed in your own wallet.</p>
</header>
<div class="actions">
<a class="btn" href="https://github.com/AbrahamPaulJ/price-lens/releases/latest">Get the app (Android APK)</a>
<span class="small">Signed APK, SHA-256 beside it on the release page.</span>
<a href="https://github.com/AbrahamPaulJ/price-lens#readme">README</a>
<a href="/privacy">Privacy</a>
</div>

<section class="shop" aria-labelledby="shop">
<div class="qr">${qrSvg(link)}</div>
<div>
<h2 id="shop">Corner Cafe, a test shop</h2>
<p class="small">A test espresso for 0.001 SOL on Solana devnet: play money, nothing real is spent. The shop is a demo wallet the Price Lens team holds. Each visit makes a new code.</p>
<ol>
<li>Open this page on a computer.</li>
<li>In Price Lens (it starts on devnet), tap <b>Pay a code</b> and point the phone at this code.</li>
<li>Pay with a devnet wallet. If it is empty, Price Lens's own <b>Get test SOL</b> button gives 0.05 devnet SOL.</li>
</ol>
<div class="code"><code id="link">${esc(link)}</code><button class="btn ghost" id="copy" type="button">Copy</button></div>
<div class="status" id="status" aria-live="polite"><span class="dot"></span>Waiting for payment. This page checks Solana devnet every 3 seconds.</div>
</div>
</section>

<footer class="small">
<p>Powered by <a href="https://www.coingecko.com/en/api">Coingecko API</a>.</p>
</footer>
</main>
<script>
(function(){
var ref=${JSON.stringify(reference)},link=${JSON.stringify(link)},st=document.getElementById("status"),started=Date.now(),timer=null,done=false,direct=false;
// The server's own paid check, used from this browser when Solana devnet refuses the server.
var check=(${checkPaid.toString()});
// end check
function rpc(method,params){return fetch(${JSON.stringify(DEVNET)},{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify({jsonrpc:"2.0",id:1,method:method,params:params})}).then(function(r){return r.json()}).then(function(d){if(d.error)throw new Error(d.error.message);return d.result})}
function ask(){if(direct)return check(rpc,ref,${JSON.stringify(SHOP)},${PRICE});
return fetch("/api/paid?reference="+encodeURIComponent(ref),{cache:"no-store"}).then(function(r){return r.json()}).then(function(d){if(d&&d.direct){direct=true;return check(rpc,ref,${JSON.stringify(SHOP)},${PRICE})}return d})}
document.getElementById("copy").onclick=function(){var b=this;var ok=function(){b.textContent="Copied";setTimeout(function(){b.textContent="Copy"},1500)};
if(navigator.clipboard){navigator.clipboard.writeText(link).then(ok,function(){})}else{var r=document.createRange();r.selectNodeContents(document.getElementById("link"));var s=getSelection();s.removeAllRanges();s.addRange(r);document.execCommand("copy");ok()}};
function short(a){return a.length>10?a.slice(0,4)+"..."+a.slice(-4):a}
function esc(s){return String(s).replace(/[&<>"]/g,function(c){return{"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]})}
function paid(d){done=true;st.className="status paid";
st.innerHTML="<strong>Paid.</strong> "+esc((d.lamports/1e9).toFixed(9).replace(/0+$/,"").replace(/\\.$/,""))+" SOL from "+esc(short(d.from||"a wallet"))+". "+
'<a href="https://solscan.io/tx/'+encodeURIComponent(d.signature)+'?cluster=devnet" target="_blank" rel="noopener">See it on Solscan</a>'+
' <p style="margin:10px 0 0"><button class="btn" type="button" onclick="location.reload()">New code</button></p>'}
function tick(){if(done)return;
if(Date.now()-started>30*60*1000){st.innerHTML='Stopped checking after 30 minutes. <button class="btn ghost" type="button" onclick="location.reload()">New code</button>';return}
if(document.hidden){timer=setTimeout(tick,3000);return}
ask().then(function(d){if(d&&d.paid)paid(d)},function(){}).then(function(){if(!done)timer=setTimeout(tick,3000)})}
timer=setTimeout(tick,3000);
})();
</script>
</body>
</html>`;
}
