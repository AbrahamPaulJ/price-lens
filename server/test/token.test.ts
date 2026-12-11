// /api/token against a mocked CoinGecko: the real USD Coin, a look-alike called USDC, an unknown address, and CoinGecko down.
// Run: npm test (node's own test runner; no packages).
import assert from "node:assert/strict";
import { test } from "node:test";
import { api, type Get } from "../src/api.ts";

const USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", COPY = "USDC2yom19PGXYCNYSbj7K5je9shQLQ7wfDkcdXyqeB", NONE = "11111111111111111111111111111111";
// Shapes as CoinGecko answered on 2026-12-11 (trimmed).
const answers: Record<string, unknown> = {
  [`/onchain/networks/solana/tokens/${USDC}`]: { data: { attributes: { address: USDC, name: "USD Coin", symbol: "USDC", decimals: 6, coingecko_coin_id: "usd-coin", price_usd: "1.0001069228" } } },
  [`/onchain/networks/solana/tokens/${USDC}/info`]: { data: { attributes: { freeze_authority: "yes", mint_authority: "yes" } } },
  [`/coins/usd-coin?localization=false&tickers=false&market_data=false&community_data=false&developer_data=false`]: { id: "usd-coin", platforms: { solana: USDC, ethereum: "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48" } },
  [`/onchain/networks/solana/tokens/${COPY}`]: { data: { attributes: { address: COPY, name: "USDC-SOL", symbol: "USDC-SOL", decimals: 6, coingecko_coin_id: null, price_usd: "1.0010016398" } } },
};
const asked: string[] = [];
const get: Get = async (path) => { asked.push(path); if (path in answers) return answers[path]; throw new Error("CoinGecko answered 404"); };
const memory = new Map<string, string>();
const cache = { get: async (k: string) => memory.get(k) ?? null, put: async (k: string, v: string) => { memory.set(k, v); } };
const call = async (address: string, g: Get = get) => { const r = await api(new URL(`http://x/api/token?address=${address}`), g, cache); return { status: r.status, body: await r.json() }; };

test("the real USD Coin comes back with the address CoinGecko lists for it", async () => {
  const { status, body } = await call(USDC);
  assert.equal(status, 200);
  assert.deepEqual(body, { address: USDC, listed: true, name: "USD Coin", symbol: "USDC", decimals: 6, coingecko_coin_id: "usd-coin", coin_address: USDC, price_usd: 1.0001069228, freeze_authority: "yes" });
});

test("a look-alike keeps its own name and has no CoinGecko coin", async () => {
  const { body } = await call(COPY);
  assert.equal(body.listed, true); assert.equal(body.coingecko_coin_id, null); assert.equal(body.coin_address, null); assert.equal(body.symbol, "USDC-SOL");
});

test("a coin id that is not a plain CoinGecko id is dropped, never put in a request", async () => {
  const odd = "7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", seen: string[] = [];
  const g: Get = async (path) => { seen.push(path); if (path.endsWith(odd)) return { data: { attributes: { address: odd, name: "X", symbol: "X", decimals: 6, coingecko_coin_id: "usd-coin/../../key?x=" } } }; throw new Error("CoinGecko answered 404"); };
  const { body } = await call(odd, g);
  assert.equal(body.coingecko_coin_id, null); assert.equal(body.coin_address, null);
  assert.equal(seen.some((p) => p.startsWith("/coins/")), false);
});

test("an address CoinGecko has never seen is not listed", async () => {
  assert.deepEqual((await call(NONE)).body, { address: NONE, listed: false });
});

test("answers are cached, and CoinGecko being down is a 502 that is not cached", async () => {
  const before = asked.length; await call(USDC); assert.equal(asked.length, before);
  const down: Get = async () => { throw new Error("CoinGecko answered 503"); };
  const fresh = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM";
  assert.equal((await call(fresh, down)).status, 502);
  assert.equal(memory.has("t:" + fresh), false);
  assert.equal((await call("not-an-address")).status, 400);
});
