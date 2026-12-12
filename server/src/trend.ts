// Deeper CoinGecko data for the "is worth" screen: how each coin moved over 7 and 30 days, what SOL cost each day for a month,
// and, for small coins a wallet holds, how much money sits in their top pool. Kept apart from api.ts so the routes merge cleanly.
import { ADDRESS, FIAT, ID, kept, type Cache, type Get } from "./api.ts";

const n = (x: unknown) => (x == null || x === "" || !Number.isFinite(Number(x)) ? null : Number(x));
/** Six significant digits: plenty for a line on a phone, and a smaller answer. */
const round = (x: number) => Number(x.toPrecision(6));
/** A small coin, for the pool line: CoinGecko gives it no market cap, or one under US$50M. */
export const SMALL_USD = 50_000_000;
/** The native SOL entry in CoinGecko's wallet balances: not a token, so it has no pool. */
const NATIVE = "11111111111111111111111111111111";

/** `count` points spread evenly over the list, first and last kept. */
export function thin(points: number[], count = 40): number[] {
  const p = points.filter((x) => Number.isFinite(x));
  if (p.length <= count) return p.map(round);
  return Array.from({ length: count }, (_, i) => round(p[Math.round((i * (p.length - 1)) / (count - 1))]));
}

/** Each coin's 7-day and 30-day change in `currency` and its last 7 days as about 40 prices, from /coins/markets. */
export async function trend(get: Get, cache: Cache, currency: string, ids: string[]) {
  const list = ids.join(",");
  return kept(cache, `tr:${currency}:${list}`, 600, async () => Object.fromEntries(
    ((await get(`/coins/markets?vs_currency=${currency}&ids=${list}&per_page=50&sparkline=true&price_change_percentage=7d,30d`)) as any[]).map((c) => [c.id, {
      change_7d: n(c.price_change_percentage_7d_in_currency), change_30d: n(c.price_change_percentage_30d_in_currency),
      spark: thin(((c.sparkline_in_7d?.price ?? []) as unknown[]).map(Number)),
    }])));
}

/** SOL's price in `currency` once a day for 30 days, then now: [[unix seconds, price], ...], from /coins/solana/market_chart. */
export async function solMonth(get: Get, cache: Cache, currency: string): Promise<[number, number][]> {
  return kept(cache, `sm:${currency}`, 900, async () => (((await get(`/coins/solana/market_chart?vs_currency=${currency}&days=30&interval=daily`)).prices ?? []) as unknown[][])
    .map(([t, p]) => [Math.floor(Number(t) / 1000), n(p)] as [number, number | null]).filter((x): x is [number, number] => x[1] != null && x[1] > 0 && Number.isFinite(x[0])).map(([t, p]) => [t, round(p)]));
}

/** For each token address: CoinGecko's market cap in US dollars, whether that makes it small, and its top pool with the most
 *  money in it (from /onchain/networks/solana/tokens/multi with top_pools). No pool data: `pool` is null, never a guess. */
export async function depth(get: Get, cache: Cache, addresses: string[]) {
  const list = addresses.join(",");
  return kept(cache, `dp:${list}`, 600, async () => {
    const d = await get(`/onchain/networks/solana/tokens/multi/${list}?include=top_pools`);
    const pools = new Map<string, any>(((d.included ?? []) as any[]).filter((x) => x?.type === "pool").map((x) => [x.id, x]));
    return ((d.data ?? []) as any[]).map((t) => {
      const a = t.attributes ?? {}, cap = n(a.market_cap_usd);
      const top = ((t.relationships?.top_pools?.data ?? []) as any[]).map((r) => pools.get(r.id)).filter(Boolean)
        .map((p) => ({ name: String(p.attributes?.name ?? ""), dex: p.relationships?.dex?.data?.id ?? null, reserve_usd: n(p.attributes?.reserve_in_usd) }))
        .filter((p) => p.reserve_usd != null && p.reserve_usd > 0).sort((x, y) => y.reserve_usd! - x.reserve_usd!)[0] ?? null;
      return { address: a.address, symbol: a.symbol ?? null, market_cap_usd: cap, small: cap == null || cap < SMALL_USD, pool: top ? { ...top, reserve_usd: Math.round(top.reserve_usd!) } : null };
    }).filter((t) => typeof t.address === "string" && ADDRESS.test(t.address));
  });
}

/** The routes: /api/trend?currency=aud&ids=solana,bonk and /api/depth?addresses=a,b. Null for any other path. */
export async function trendRoutes(url: URL, get: Get, cache: Cache): Promise<{ status: number; body: unknown } | null> {
  const q = url.searchParams;
  if (url.pathname === "/api/trend") {
    const currency = (q.get("currency") ?? "").toLowerCase();
    if (!FIAT.includes(currency)) return { status: 400, body: { error: "Price Lens doesn't know that money." } };
    const ids = [...new Set((q.get("ids") ?? "").split(",").filter((x) => ID.test(x)))].slice(0, 40).sort();
    if (!ids.length) return { status: 400, body: { error: "Which coins?" } };
    const coins = await trend(get, cache, currency, ids);
    // The month of SOL is extra: without it the screen still shows the coins, so its failure is not the route's.
    const sol = await solMonth(get, cache, currency).catch((e) => { console.error(String(e)); return null; });
    return { status: 200, body: { at: Math.floor(Date.now() / 1000), currency, coins, sol_30d: sol } };
  }
  if (url.pathname === "/api/depth") {
    const list = [...new Set((q.get("addresses") ?? "").split(",").filter((x) => ADDRESS.test(x) && x !== NATIVE))].slice(0, 30).sort();
    if (!list.length) return { status: 200, body: [] };
    return { status: 200, body: await depth(get, cache, list) };
  }
  return null;
}
