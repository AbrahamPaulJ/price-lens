// The app's only server. It holds the CoinGecko key, so no key ever ships inside the APK.
import { gift } from "./tap.ts";
import { trendRoutes } from "./trend.ts";

export type Get = (path: string) => Promise<any>;
export const client = (key: string): Get => async (path) => {
  for (let i = 0; ; i++) {
    const r = await fetch("https://pro-api.coingecko.com/api/v3" + path, { headers: { "x-cg-pro-api-key": key, accept: "application/json" } });
    if (r.ok) return r.json();
    if (i < 2 && (r.status === 429 || r.status >= 500)) { await new Promise((d) => setTimeout(d, 600 * 2 ** i)); continue; }
    throw new Error(`CoinGecko answered ${r.status}`);
  }
};

/** Shown for every price unless the user picks others. SKR is Seeker's own coin. */
export const DEFAULT = ["solana", "usd-coin", "seeker", "bitcoin", "ethereum", "bonk", "jupiter-exchange-solana"];
/** National money CoinGecko prices coins in. */
export const FIAT = ["usd", "aud", "eur", "gbp", "jpy", "inr", "cad", "chf", "cny", "hkd", "sgd", "nzd", "krw", "idr", "php", "thb", "myr", "vnd", "twd", "brl", "mxn", "ars", "clp", "zar", "ngn", "aed", "sar", "ils", "try", "pln", "czk", "huf", "dkk", "nok", "sek", "uah", "pkr", "bdt", "lkr", "kwd", "bhd", "gel", "mmk", "rub"];
export const ID = /^[a-z0-9-]{1,80}$/, ADDRESS = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

export type Cache = { get(k: string): Promise<string | null>; put(k: string, v: string, seconds: number): Promise<void> };
export const kept = async <T>(cache: Cache, k: string, seconds: number, make: () => Promise<T>): Promise<T> => {
  const v = await cache.get(k);
  if (v) return JSON.parse(v);
  const x = await make(); await cache.put(k, JSON.stringify(x), seconds); return x;
};

/** A Solana coin's address checked with CoinGecko. `listed: false` when CoinGecko has never seen the address. */
export async function token(get: Get, address: string) {
  const t = await get(`/onchain/networks/solana/tokens/${address}`).catch((e) => { if (String(e).includes(" 404")) return null; throw e; });
  const a = t?.data?.attributes;
  if (!a) return { address, listed: false };
  const id: string | null = typeof a.coingecko_coin_id === "string" && ID.test(a.coingecko_coin_id) ? a.coingecko_coin_id : null;
  // The address CoinGecko lists for that coin on Solana: a copy can borrow a coin's name, but not its address.
  const coin = id ? await get(`/coins/${id}?localization=false&tickers=false&market_data=false&community_data=false&developer_data=false`) : null; // no answer: a 502, never cached
  const info = await get(`/onchain/networks/solana/tokens/${address}/info`).catch(() => null);
  const n = (x: unknown) => (x == null || x === "" || !Number.isFinite(Number(x)) ? null : Number(x));
  return {
    address: a.address ?? address, listed: true, name: a.name ?? null, symbol: a.symbol ?? null, decimals: n(a.decimals),
    coingecko_coin_id: id, coin_address: coin?.platforms?.solana ?? null, price_usd: n(a.price_usd),
    freeze_authority: info?.data?.attributes?.freeze_authority ?? null,
  };
}

/** A coin's logo, as CoinGecko has it: the picture itself, passed through, so the phone asks only this server. The address of
 *  the picture is kept for a day; the phone keeps the picture. Only pictures on CoinGecko's own hosts are passed on. */
export async function logo(get: Get, cache: Cache, id: string, load: (u: string) => Promise<Response> = (u) => fetch(u)): Promise<Response> {
  const none = (status: number) => new Response(null, { status });
  if (!ID.test(id)) return none(400);
  try {
    const at = await kept(cache, "lg:" + id, 86400, async () => String(((await get(`/coins/markets?vs_currency=usd&ids=${id}&per_page=1`)) as any[])[0]?.image ?? ""));
    let u: URL; try { u = new URL(at); } catch { return none(404); }
    if (u.protocol !== "https:" || !/(^|\.)coingecko\.com$/.test(u.hostname)) return none(404);
    const r = await load(u.toString()), type = r.headers.get("content-type") ?? "";
    if (!r.ok || !type.startsWith("image/")) return none(404);
    return new Response(r.body, { headers: { "content-type": type, "cache-control": "public, max-age=604800" } });
  } catch (e) { console.error(String(e)); return none(502); }
}

export async function api(url: URL, get: Get, cache: Cache, tap?: string): Promise<Response> {
  const q = url.searchParams, send = (d: unknown, status = 200) => new Response(JSON.stringify(d), { status, headers: { "content-type": "application/json; charset=utf-8" } });
  try {
    // 7- and 30-day moves, a month of SOL, and pool money for small coins: trend.ts.
    const more = await trendRoutes(url, get, cache);
    if (more) return send(more.body, more.status);
    // Prices of coins in every national currency, a minute old at most.
    if (url.pathname === "/api/prices") {
      const ids = [...new Set([...DEFAULT, ...(q.get("ids") ?? "").split(",").filter((x) => ID.test(x))])].slice(0, 40).sort();
      const d = await kept(cache, "p:" + ids.join(","), 60, async () => ({ at: Math.floor(Date.now() / 1000), prices: await get(`/simple/price?ids=${ids.join(",")}&vs_currencies=${FIAT.join(",")}&include_24hr_change=true`) }));
      const info = await kept(cache, "i:" + ids.join(","), 3600, async () => Object.fromEntries(((await get(`/coins/markets?vs_currency=usd&ids=${ids.join(",")}&per_page=50`)) as any[]).map((c) => [c.id, { symbol: c.symbol.toUpperCase(), name: c.name, image: c.image }])));
      return send({ ...d, info, fiat: FIAT });
    }
    if (url.pathname === "/api/search") {
      const s = (q.get("q") ?? "").trim().slice(0, 40);
      if (!s) return send([]);
      const d = await kept(cache, "s:" + s.toLowerCase(), 3600, () => get(`/search?query=${encodeURIComponent(s)}`));
      return send((d.coins ?? []).slice(0, 8).map((c: any) => ({ id: c.id, symbol: c.symbol, name: c.name, image: c.large ?? c.thumb, rank: c.market_cap_rank })));
    }
    // The coins in a wallet that CoinGecko can price, biggest first.
    if (url.pathname === "/api/wallet") {
      const w = q.get("address") ?? "";
      if (!ADDRESS.test(w)) return send({ error: "That isn't a Solana address." }, 400);
      const d = await kept(cache, "w:" + w, 120, () => get(`/onchain/wallets/${w}/balances?networks=solana&per_page=100`));
      const l: any[] = d.data?.attributes?.balances ?? [];
      return send(l.filter((b) => b.coingecko_coin_id && Number(b.value_usd) >= 1).sort((a, b) => b.value_usd - a.value_usd).slice(0, 12)
        .map((b) => ({ id: b.coingecko_coin_id, address: b.address ?? null, symbol: b.symbol, name: b.name, amount: Number(b.balance), usd: Math.round(Number(b.value_usd) * 100) / 100 })));
    }
    // A coin a payment code asks for, as CoinGecko sees it on Solana's main network: its name, decimals, CoinGecko coin and,
    // for a listed coin, the Solana address CoinGecko gives that coin. The app pays only when the code's address IS that address.
    if (url.pathname === "/api/token") {
      const m = q.get("address") ?? "";
      if (!ADDRESS.test(m)) return send({ error: "That isn't a Solana address." }, 400);
      return send(await kept(cache, "t:" + m, 600, () => token(get, m)));
    }
    // Devnet play money for trying a payment: a signed gift the phone sends to Solana. Once an hour per wallet, 80 a day in all.
    if (url.pathname === "/api/drip") {
      const w = q.get("address") ?? "", hash = q.get("blockhash") ?? "", day = "n:" + new Date().toISOString().slice(0, 10), n = Number(await cache.get(day)) || 0;
      if (!ADDRESS.test(w) || !ADDRESS.test(hash) || !tap) return send({ error: "No tap here." }, 400);
      if (await cache.get("d:" + w)) return send({ error: "Test SOL was sent to this wallet less than an hour ago." }, 429);
      if (n >= 80) return send({ error: "The tap is empty for today. Try faucet.solana.com." }, 429);
      const tx = await gift(tap, w, hash).catch((e) => { console.error(String(e)); return null; });
      if (!tx) return send({ error: "The tap couldn't sign. Try again." }, 500);
      await cache.put("d:" + w, "1", 3600); await cache.put(day, String(n + 1), 86400);
      return send({ tx });
    }
    return send({ error: "not found" }, 404);
  } catch (e) {
    console.error(String(e));
    return send({ error: "CoinGecko didn't answer. Try again in a minute." }, 502);
  }
}
