// Corner Cafe, a test shop on the site: a fresh devnet Solana Pay code per visit, and a check on Solana that it was paid.
// The payee is a demo shop wallet the Price Lens team holds; devnet money is play money.
import qrcode from "qrcode-generator";
import { FIAT } from "./api.ts";

/** One-tap examples for the site's price box: prices, not addresses, so they cannot go stale. Each currency is one CoinGecko prices. */
export const EXAMPLES = [
  { label: "A coffee in Paris, €4.50", amount: "4.50", cur: "eur" },
  { label: "Ramen in Tokyo, ¥1,200", amount: "1200", cur: "jpy" },
  { label: "Dinner for three in Sydney, A$45", amount: "45", cur: "aud" },
];

/** A made-up menu on the page, so the app's camera has prices to read next to the pay code. The same formats as our test card. */
export const MENU: [string, string][] = [["Flat white", "$6.50"], ["Croissant", "A$5.20"], ["Pizza", "\u20ac12,90"], ["Ramen", "\u00a51,200"]];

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

/** GET /api/cafe: a fresh Corner Cafe code for the app's own "Try a test payment", so a judge with one phone needs no second screen.
 *  The same link the front page shows; /api/paid answers for its reference. Devnet only. */
export function cafeRoute(reference: string = newReference()): Response {
  return new Response(JSON.stringify({ link: payLink(reference), reference, shop: SHOP, label: "Corner Cafe", lamports: PRICE, network: "devnet",
    note: "Corner Cafe is a demo shop wallet the Price Lens team holds. Devnet money is play money." }),
    { headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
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
<link rel="icon" type="image/png" href="/favicon.png">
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
@media (max-width:700px){.shop{grid-template-columns:1fr}.left{max-width:320px;margin:0 auto;width:100%}}
.qr{background:#fff;border-radius:12px;padding:6px;width:100%}
.qr svg{display:block;width:100%;height:auto}
.menu{background:#fff;color:#1b1b1f;border-radius:12px;padding:14px 18px;margin-top:14px}
.menu-h{font-weight:700;font-size:1.15rem;margin:0 0 8px}
.menu .item{display:flex;justify-content:space-between;gap:16px;font-size:1.2rem;margin:0 0 3px}
.menu .small{color:#5d5d66;margin:8px 0 0}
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
.top{display:grid;grid-template-columns:minmax(0,1.1fr) minmax(0,1fr);grid-template-areas:"a try" "b try";column-gap:28px;align-items:start;margin-bottom:28px}
.lead-a{grid-area:a}.lead-b{grid-area:b}.try{grid-area:try}
@media (max-width:860px){.top{grid-template-columns:1fr;grid-template-areas:"a" "try" "b";row-gap:20px}}
.qr figcaption{text-align:center;color:#1b1b1f;font-size:.9rem;font-weight:600;padding:2px 0 6px}
.brand{font-weight:700;color:var(--accent);margin:0 0 6px;font-size:1rem}
.lead h1{font-size:2.3rem;line-height:1.15;margin:0 0 12px}
.lead .actions{margin:16px 0 10px}
.actions a:not(.btn){display:inline-block;padding:10px 2px}
.lead p.small{font-size:.9rem;margin:0}
.lead p.brand{font-size:1rem}
.try{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:22px}
.try label{display:block;font-weight:600;margin:6px 0 8px}
.row{display:flex;flex-wrap:wrap;gap:8px}
.row input,.row select{font:inherit;color:var(--ink);background:var(--bg);border:1px solid var(--soft);border-radius:10px;padding:9px 12px}
.row input{flex:1 1 140px;min-width:0}
.row input::placeholder{color:var(--soft);opacity:1}
.ex-label{margin:14px 0 6px}
.examples{display:flex;flex-wrap:wrap;gap:8px}
.ex{font:inherit;font-size:.95rem;color:var(--ink);background:var(--bg);border:1px solid var(--line);border-radius:999px;padding:7px 14px;cursor:pointer;text-align:left}
.ex:hover,.ex:focus-visible{border-color:var(--accent)}
.out{margin-top:16px;border-radius:12px;padding:14px;background:var(--bg);border:1px solid var(--line);min-height:64px}
.out .big{font-size:1.35rem;font-weight:700;margin:2px 0}
.code-label{margin:12px 0 0}
</style>
</head>
<body>
<main>
<div class="top">
<header class="lead lead-a">
<p class="brand">Price Lens, an Android app</p>
<h1>See any price in crypto, then pay it.</h1>
<p>Point your phone's camera at a price tag, a menu or a bill, in any of 44 currencies. Price Lens shows what it costs in <b>SOL</b> (Solana's own coin) or <b>USDC</b> (a coin worth one US dollar), at CoinGecko's live price.</p>
</header>
<div class="lead lead-b">
<p>Then Price Lens pays the shop's <b>Solana Pay code</b> (a QR code that asks for a payment on Solana), or splits the bill between friends. Your own wallet app signs every payment.</p>
<div class="actions">
<a class="btn" href="https://github.com/AbrahamPaulJ/price-lens/releases/latest">Get the app for Android</a>
<a href="https://github.com/AbrahamPaulJ/price-lens#readme">How it works</a>
<a href="/privacy">Privacy</a>
<a href="/terms">Terms</a>
</div>
<p class="small">Not on Google Play yet: the button opens the install file (an APK) on GitHub, with its fingerprint to check it. You also need a Solana wallet app, such as Solflare. No iPhone version yet. No Android phone? Try the box on this page.</p>
</div>

<section class="try" aria-labelledby="try">
<h2 id="try">Try it here, no phone needed</h2>
<form id="tryform" autocomplete="off">
<label for="amount">Type a price you see in a shop, on a menu or on a bill, and pick its currency. The app reads this from the camera.</label>
<div class="row">
<input id="amount" name="amount" inputmode="decimal" placeholder="e.g. 4.50" aria-describedby="tryout">
<select id="cur" name="cur" aria-label="Currency">${FIAT.map((c) => `<option value="${c}"${c === "usd" ? " selected" : ""}>${c.toUpperCase()}</option>`).join("")}</select>
<button class="btn" type="submit">Show in crypto</button>
</div>
</form>
<p class="small ex-label">No price to hand? Tap one:</p>
<div class="examples">${EXAMPLES.map((e) => `<button type="button" class="ex" data-amount="${e.amount}" data-cur="${e.cur}">${esc(e.label)}</button>`).join("")}</div>
<div class="out" id="tryout" aria-live="polite"><span class="small">The answer shows here: the same sum in SOL and USDC at CoinGecko's price, at most a minute old.</span></div>
</section>
</div>

<section class="shop" aria-labelledby="shop">
<div class="left">
<figure class="qr" style="margin:0">${qrSvg(link)}<figcaption>Scan this code with Price Lens</figcaption></figure>
<div class="menu" aria-label="Corner Cafe's menu, for the app's camera">
<p class="menu-h">Corner Cafe menu</p>
${MENU.map(([what, price]) => `<p class="item"><span>${esc(what)}</span><b>${esc(price)}</b></p>`).join("\n")}
<p class="small">Made-up prices for the camera to read: point Price Lens at them and tap one.</p>
</div>
</div>
<div>
<h2 id="shop">Corner Cafe, a test shop: pay it with the app</h2>
<p>Corner Cafe sells a test espresso for 0.001 SOL. This square is its Solana Pay code: scan it with Price Lens, pay, and this page turns green when the payment lands on Solana.</p>
<p class="small">It runs on <b>devnet</b>, Solana's test network: play money, nothing real is spent. The shop is a demo wallet the Price Lens team holds. Each visit makes a new code.</p>
<ol>
<li>Open this page on a computer, so the phone can scan the screen. <span class="small">(On your phone now? Use the box above, or come back on a computer.)</span></li>
<li>In Price Lens (it starts on devnet), tap <b>Scan a price or a pay code</b> and point the phone at this code. A card for Corner Cafe appears: tap <b>Review</b>.</li>
<li>Tap <b>Pay</b> and approve in your wallet app. If it holds too little test SOL, Price Lens sends it 0.05 devnet SOL by itself, once an hour per wallet (before version 2.1: tap <b>Get test SOL</b>).</li>
</ol>
<p class="small code-label">The same code as a link, for a wallet that takes a pasted link:</p>
<div class="code"><code id="link">${esc(link)}</code><button class="btn ghost" id="copy" type="button">Copy</button></div>
<div class="status" id="status" aria-live="polite"><span class="dot"></span>Waiting for your test payment. This page checks Solana devnet every 3 seconds.</div>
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
// The price box: a typed price in SOL and USDC, from the same CoinGecko prices the app uses (/api/prices).
(function(){
var f=document.getElementById("tryform"),a=document.getElementById("amount"),c=document.getElementById("cur"),out=document.getElementById("tryout"),kept=null;
var euro="AT BE CY DE EE ES FI FR GR HR IE IT LT LU LV MT NL PT SI SK".split(" "),local={US:"usd",AU:"aud",GB:"gbp",IN:"inr",JP:"jpy",CA:"cad",NZ:"nzd",SG:"sgd",CH:"chf",HK:"hkd",KR:"krw",BR:"brl",MX:"mxn",ZA:"zar",AE:"aed",PH:"php",ID:"idr",MY:"myr",TH:"thb",NG:"ngn",PK:"pkr"};
try{var reg=String(navigator.language||"").split("-")[1]||"";reg=reg.toUpperCase();var mine=euro.indexOf(reg)>=0?"eur":local[reg];if(mine&&c.querySelector('option[value="'+mine+'"]'))c.value=mine}catch(e){}
function esc(s){return String(s).replace(/[&<>"]/g,function(x){return{"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[x]})}
function load(){if(kept&&Date.now()-kept.t<60000)return Promise.resolve(kept.d);
return fetch("/api/prices",{cache:"no-store"}).then(function(r){if(!r.ok)throw new Error("status "+r.status);return r.json()}).then(function(d){if(!d||!d.prices||!d.prices.solana)throw new Error("no prices");kept={t:Date.now(),d:d};return d})}
function money(x,cur){try{return new Intl.NumberFormat(undefined,{style:"currency",currency:cur.toUpperCase()}).format(x)}catch(e){return x+" "+cur.toUpperCase()}}
function show(){var v=Number(String(a.value).replace(/[, ]/g,"")),cur=c.value;
if(!(v>0&&v<1e12)){out.innerHTML="<span class='small'>Type a price first, such as 4.50, or tap an example.</span>";a.focus();return}
out.innerHTML="<span class='small'>Asking CoinGecko...</span>";
load().then(function(d){var s=d.prices.solana[cur],u=d.prices["usd-coin"]&&d.prices["usd-coin"][cur];if(!s||!u)throw new Error("no price in "+cur);
var at=new Date(d.at*1000).toLocaleTimeString([],{hour:"2-digit",minute:"2-digit"});
out.innerHTML="<div class='small'>"+esc(money(v,cur))+" is about</div>"+
"<div class='big'>"+esc((v/s).toLocaleString(undefined,{maximumSignificantDigits:4}))+" SOL</div>"+
"<div class='big'>"+esc((v/u).toLocaleString(undefined,{minimumFractionDigits:2,maximumFractionDigits:2}))+" USDC</div>"+
"<div class='small'>CoinGecko price at "+esc(at)+": 1 SOL is "+esc(money(s,cur))+". In the app, the camera reads the price and one tap pays it.</div>"},
function(){out.innerHTML="<span class='small'>CoinGecko did not answer. Try again in a minute.</span>"})}
f.onsubmit=function(e){e.preventDefault();show()};
var ex=document.querySelectorAll(".ex");for(var i=0;i<ex.length;i++)ex[i].onclick=function(){a.value=this.getAttribute("data-amount");c.value=this.getAttribute("data-cur");show()};
})();
</script>
</body>
</html>`;
}
