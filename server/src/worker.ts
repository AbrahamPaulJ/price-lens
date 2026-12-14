// Cloudflare Worker for Price Lens. Caches answers in memory for a minute or so; a cold start just asks CoinGecko again.
import { api, client, logo } from "./api.ts";
import { FAVICON } from "./favicon.ts";
import { DEVNET, cafeRoute, newReference, page, paidRoute, rpcClient } from "./shop.ts";

type Env = { COINGECKO_API_KEY: string; TAP_SECRET?: string; SOLANA_RPC?: string };
const memory = new Map<string, { v: string; until: number }>();
const cache = {
  get: async (k: string) => { const x = memory.get(k); return x && x.until > Date.now() ? x.v : null; },
  put: async (k: string, v: string, s: number) => { if (memory.size > 500) memory.clear(); memory.set(k, { v, until: Date.now() + s * 1000 }); },
};
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/api/health") return new Response(JSON.stringify({ ok: true, coingecko: !!env.COINGECKO_API_KEY, tap: !!env.TAP_SECRET, network: "devnet" }), { headers: { "content-type": "application/json" } });
    // Corner Cafe on the front page: was its devnet code paid? SOLANA_RPC can point at another devnet RPC service.
    if (url.pathname === "/api/paid") return paidRoute(url, rpcClient(env.SOLANA_RPC || DEVNET), cache);
    if (url.pathname === "/api/cafe") return cafeRoute();
    if (url.pathname === "/api/logo") return logo(client(env.COINGECKO_API_KEY), cache, url.searchParams.get("id") ?? "");
    if (url.pathname.startsWith("/api/")) return api(url, client(env.COINGECKO_API_KEY), cache, env.TAP_SECRET);
    // Lets wallets check that the Price Lens app really belongs to this site (the identity the app gives Seeker Connect).
    if (url.pathname === "/.well-known/assetlinks.json") return new Response(JSON.stringify([{ relation: ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"],
      target: { namespace: "android_app", package_name: "com.price_lens", sha256_cert_fingerprints: ["1D:E9:F1:63:9B:20:E8:C6:AD:0B:A3:E1:76:F8:3F:D4:2C:4A:6F:49:89:2E:0B:5E:BF:CC:63:8B:9E:CF:76:7E"] } }]), { headers: { "content-type": "application/json" } });
    if (url.pathname === "/favicon.png" || url.pathname === "/favicon.ico") return new Response(Uint8Array.from(atob(FAVICON), (c) => c.charCodeAt(0)), { headers: { "content-type": "image/png", "cache-control": "public, max-age=86400" } });
    if (url.pathname === "/terms") return new Response(TERMS, { headers: { "content-type": "text/plain; charset=utf-8" } });
    if (url.pathname === "/privacy") return new Response(PRIVACY, { headers: { "content-type": "text/plain; charset=utf-8" } });
    if (url.pathname === "/" || url.pathname === "/index.html") return new Response(page(newReference()), { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
    return new Response("Not found. Price Lens: https://price-lens.longtail-apps.workers.dev/ Powered by Coingecko API: https://www.coingecko.com/en/api", { status: 404, headers: { "content-type": "text/plain; charset=utf-8" } });
  },
};
export { cache };

const TERMS = `Price Lens terms of use

What it is: Price Lens is a free Android app that reads a price with the camera, shows what it costs in crypto at CoinGecko's price, and builds a Solana payment for your own wallet app to approve. Its source code is public under the MIT licence: https://github.com/AbrahamPaulJ/price-lens
Your wallet, your keys: Price Lens never holds your money or your keys. Every payment is shown to you and approved by you in your wallet app. A payment that Solana has confirmed cannot be undone by Price Lens.
Test money first: the app starts on devnet, Solana's test network, where SOL and USDC are play money with no value. Real SOL or real USDC is spent only after you turn on "Real money" in Settings, and then up to US$50 a payment.
Prices: amounts are worked out from CoinGecko's prices at that moment and held for one minute. They are not an exchange quote and can differ from what a shop or an exchange would give you. Check the amount and the address on the pay screen and in your wallet before you approve.
The test shop: "Corner Cafe" on this site is a demo wallet the Price Lens team holds. It sells nothing. Pay it with devnet play money only.
Not advice: nothing in the app or on this site is financial, tax or legal advice. The lines about how a coin moved say what happened, not what will.
No warranty: the app and this site are provided as they are, without warranty of any kind, as the MIT licence says. Use them at your own risk, and only where using crypto is lawful for you.
Fair use: do not use the app or this site to break the law, and do not overload the server or its test tap.
Changes: these terms may change with a new version of the app; this page always shows the current text.
Privacy: https://price-lens.longtail-apps.workers.dev/privacy
Contact: open an issue at https://github.com/AbrahamPaulJ/price-lens/issues
Powered by Coingecko API: https://www.coingecko.com/en/api
`;

const PRIVACY = `Price Lens privacy

The camera: prices are read on your phone. No picture or text from the camera leaves the phone.
Prices: the app asks this server for coin prices, and for the coins on screen (including your wallet's) how they moved over 7 and 30 days in your money. The server asks CoinGecko and keeps prices for a minute, moves for ten minutes and SOL's month for fifteen.
Coin logos: the app asks this server for a coin's logo by the coin's CoinGecko name (for example "solana"); the server fetches the picture from CoinGecko and passes it on. The phone keeps the picture, so it asks once per coin.
Your wallet: if you connect one, the app sends its public address to this server to list the coins it holds (CoinGecko data), and to the tap to send test SOL. Addresses are kept in memory for at most an hour, to limit the tap. Nothing is stored or sold.
Payments: your wallet signs them on your phone. The server never sees or holds your keys.
Pools: the app sends the token addresses of the coins your wallet holds (public coin addresses, not yours) to this server, which asks CoinGecko's onchain data for each coin's market cap and top pool; only small coins get a line. Answers are kept for ten minutes.
USDC codes: when a payment code asks for a coin other than SOL, the app sends that coin's address (a public token address, not yours) to this server, which asks CoinGecko whether it is the USD Coin CoinGecko lists. Answers are kept for ten minutes.
Networks: devnet is the default, and its payments, test SOL and test USDC are play money. Real SOL or real USDC is spent only if you turn on "Real money" in the app's Settings, up to US$50 a payment, and your wallet shows each payment and asks you to approve it. The test SOL tap is devnet only.
Solana: the app talks to Solana's public servers (api.devnet.solana.com, or api.mainnet-beta.solana.com for real money) directly: your wallet's public address for its balance and USDC account, the payments you send, and, while a split is open, each share's code reference every few seconds to see if it was paid. This server is not involved.
Kept on your phone only: your payments list, the prices you looked at and the prices you watch. They are not sent anywhere, and clearing the app's data removes them.
Alerts: off unless you turn them on. Then, about every 15 minutes, the app asks this server for SOL's price (the same request as when the app is open, with nothing about you) and shows a notification on your phone when a watched price has moved 5%. Android asks you to allow notifications first.
Powered by Coingecko API: https://www.coingecko.com/en/api
`;
