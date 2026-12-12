// /api/trend and /api/depth against a stand-in CoinGecko. Numbers and shapes as CoinGecko answered on 2026-12-12 (trimmed;
// the 7-day sparklines, 168 hourly prices each, are made up here to keep the file short).
import assert from "node:assert/strict";
import { test } from "node:test";
import { api, type Get } from "../src/api.ts";
import { thin } from "../src/trend.ts";

const hours = (from: number) => Array.from({ length: 168 }, (_, i) => from + i * 0.01);
const BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", PNUT = "2qEHjDLDLbuBgRYvsxhc5D6uDWAivNFZGan56P1tpump", NOPOOL = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM";
const answers: Record<string, unknown> = {
  "/coins/markets?vs_currency=aud&ids=bonk,solana&per_page=50&sparkline=true&price_change_percentage=7d,30d": [
    { id: "solana", current_price: 88.24, price_change_percentage_7d_in_currency: -0.1219, price_change_percentage_30d_in_currency: -30.9623, sparkline_in_7d: { price: hours(88) } },
    { id: "bonk", current_price: 2.91e-6, price_change_percentage_7d_in_currency: 11.1276, price_change_percentage_30d_in_currency: null, sparkline_in_7d: { price: [] } },
  ],
  "/coins/solana/market_chart?vs_currency=aud&days=30&interval=daily": {
    prices: [[1794528000000, 119.93495620370062], [1794614400000, 115.57609406194538], [1797033600000, 87.88765316496745], [1797040270000, 88.26888381627626]],
  },
  [`/onchain/networks/solana/tokens/multi/${PNUT},${NOPOOL},${BONK}?include=top_pools`]: {
    data: [
      { id: `solana_${BONK}`, type: "token", attributes: { address: BONK, symbol: "Bonk", market_cap_usd: "167228230.904108" }, relationships: { top_pools: { data: [{ id: "solana_5zpy", type: "pool" }] } } },
      { id: `solana_${PNUT}`, type: "token", attributes: { address: PNUT, symbol: "Pnut", market_cap_usd: "23033955.546535" }, relationships: { top_pools: { data: [{ id: "solana_4AZR", type: "pool" }, { id: "solana_small", type: "pool" }] } } },
      { id: `solana_${NOPOOL}`, type: "token", attributes: { address: NOPOOL, symbol: "X", market_cap_usd: null }, relationships: { top_pools: { data: [] } } },
    ],
    included: [
      { id: "solana_5zpy", type: "pool", attributes: { name: "Bonk / SOL", reserve_in_usd: "183194.255" }, relationships: { dex: { data: { id: "orca", type: "dex" } } } },
      { id: "solana_4AZR", type: "pool", attributes: { name: "Pnut / SOL", reserve_in_usd: "1696025.0293" }, relationships: { dex: { data: { id: "raydium", type: "dex" } } } },
      { id: "solana_small", type: "pool", attributes: { name: "Pnut / USDC", reserve_in_usd: "12000.4" }, relationships: { dex: { data: { id: "meteora", type: "dex" } } } },
    ],
  },
};
const asked: string[] = [];
const get: Get = async (path) => { asked.push(path); if (path in answers) return structuredClone(answers[path]); throw new Error("CoinGecko answered 404"); };
const fresh = () => { const memory = new Map<string, string>(); return { get: async (k: string) => memory.get(k) ?? null, put: async (k: string, v: string) => { memory.set(k, v); } }; };
const call = async (path: string, g: Get = get, cache = fresh()) => { const r = await api(new URL("http://x" + path), g, cache); return { status: r.status, body: await r.json() as any }; };

test("thin keeps about 40 evenly spread points, first and last included", () => {
  const p = thin(hours(88));
  assert.equal(p.length, 40); assert.equal(p[0], 88); assert.equal(p[39], 89.67);
  assert.deepEqual(thin([1, 2, 3]), [1, 2, 3]);
  assert.deepEqual(thin([1, NaN, 2]), [1, 2]);
});

test("/api/trend gives each coin's 7- and 30-day change, a thinned sparkline, and a month of SOL in that money", async () => {
  const { status, body } = await call("/api/trend?currency=AUD&ids=solana,bonk,solana,../key");
  assert.equal(status, 200); assert.equal(body.currency, "aud");
  assert.deepEqual(Object.keys(body.coins).sort(), ["bonk", "solana"]);
  assert.equal(body.coins.solana.change_7d, -0.1219); assert.equal(body.coins.solana.change_30d, -30.9623); assert.equal(body.coins.solana.spark.length, 40);
  assert.equal(body.coins.bonk.change_30d, null); assert.deepEqual(body.coins.bonk.spark, []); // missing is null, never 0
  assert.deepEqual(body.sol_30d[0], [1794528000, 119.935]); // 13 Nov 2026 00:00 UTC, in seconds
  assert.equal(body.sol_30d.length, 4);
});

test("/api/trend: a month of SOL that CoinGecko won't give is null, and the coins still come back", async () => {
  const noChart: Get = async (p) => { if (p.includes("market_chart")) throw new Error("CoinGecko answered 503"); return get(p); };
  const { status, body } = await call("/api/trend?currency=aud&ids=solana,bonk", noChart);
  assert.equal(status, 200); assert.equal(body.sol_30d, null); assert.equal(body.coins.solana.change_30d, -30.9623);
});

test("/api/trend refuses an unknown money or no coins, and caches answers", async () => {
  assert.equal((await call("/api/trend?currency=xyz&ids=solana")).status, 400);
  assert.equal((await call("/api/trend?currency=aud&ids=")).status, 400);
  const cache = fresh(); await call("/api/trend?currency=aud&ids=solana,bonk", get, cache);
  const before = asked.length; await call("/api/trend?currency=aud&ids=bonk,solana", get, cache); assert.equal(asked.length, before);
  const down: Get = async () => { throw new Error("CoinGecko answered 503"); };
  assert.equal((await call("/api/trend?currency=eur&ids=solana", down)).status, 502);
});

test("/api/depth: market cap, small or not, and the top pool with the most money; no pool data is null", async () => {
  const { status, body } = await call(`/api/depth?addresses=${BONK},${PNUT},${NOPOOL},11111111111111111111111111111111,nope`);
  assert.equal(status, 200);
  const by = Object.fromEntries(body.map((t: any) => [t.address, t]));
  assert.deepEqual(by[PNUT], { address: PNUT, symbol: "Pnut", market_cap_usd: 23033955.546535, small: true, pool: { name: "Pnut / SOL", dex: "raydium", reserve_usd: 1696025 } });
  assert.equal(by[BONK].small, false); assert.equal(by[BONK].pool.reserve_usd, 183194);
  assert.deepEqual(by[NOPOOL], { address: NOPOOL, symbol: "X", market_cap_usd: null, small: true, pool: null });
  assert.deepEqual((await call("/api/depth?addresses=11111111111111111111111111111111")).body, []); // native SOL is not a token
});

test("/api/wallet now says each coin's address, so the app can ask about its pool", async () => {
  const W = "8aP6hexNrALzNhR6fzvNWB4yz3atDzU24LCyGUYKGhgM";
  const g: Get = async () => ({ data: { attributes: { balances: [{ address: PNUT, coingecko_coin_id: "peanut-the-squirrel", symbol: "Pnut", name: "Peanut the Squirrel", balance: "100", value_usd: "2.3" }] } } });
  const { body } = await call(`/api/wallet?address=${W}`, g);
  assert.deepEqual(body, [{ id: "peanut-the-squirrel", address: PNUT, symbol: "Pnut", name: "Peanut the Squirrel", amount: 100, usd: 2.3 }]);
});
