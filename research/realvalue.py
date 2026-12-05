"""What is a wallet really worth? Rule fixed before looking (Dec 5, 16:20 Adelaide): wallets that bought a busy small coin in the last few hours.
For each wallet, its coins worth $5+ by CoinGecko's price (not SOL, digital dollars or wrapped coins): the value at that price against a live Jupiter offer
to sell all of it for USDC. A coin 'can't be sold' when Jupiter has no offer. Saves as it goes."""
import json, os, random, statistics as st, sys, time, urllib.error, urllib.request
from pathlib import Path
sys.stdout.reconfigure(encoding="utf-8")
K = os.environ["COINGECKO_API_KEY"]; D = Path(__file__).parent; OUT = D / "realvalue.json"; T0 = time.time()
USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
SKIP = {"So11111111111111111111111111111111111111112", USDC, "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", "USD1ttGY1N17NEEHLmELoaybftRBUSErhqYiQzvEmuB", "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij"}
def http(u, h=None):
    for n in range(5):
        try: return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "research", **(h or {})}), timeout=40))
        except urllib.error.HTTPError as e:
            if e.code == 429: time.sleep(6 + 3 * n); continue
            return {"error": e.code}
        except Exception: time.sleep(2 + n)
    return {"error": "none"}
cg = lambda p: http("https://pro-api.coingecko.com/api/v3" + p, {"x-cg-pro-api-key": K})
S = json.load(open(OUT)) if OUT.exists() else {"wallets": {}, "pick": []}
if not S["pick"]:
    now = int(time.time()); ws = set()
    for p in cg("/onchain/pools/megafilter?networks=solana&dexes=pumpswap&sort=h24_volume_usd_desc&reserve_in_usd_min=20000&tx_count_min=500&page=1").get("data", [])[:12]:
        t = p["relationships"]["base_token"]["data"]["id"].split("_", 1)[1]
        for x in cg(f"/onchain/networks/solana/tokens/{t}/trades/range?from={now - 6 * 3600}&to={now}&per_page=300&trade_volume_in_usd_greater_than=20").get("data") or []:
            if x["attributes"]["to_token_address"] == t: ws.add(x["attributes"]["tx_from_address"])
    S["pick"] = random.Random(7).sample(sorted(ws), min(80, len(ws)))
for w in S["pick"]:
    if w in S["wallets"] or time.time() - T0 > 500: continue
    b = (cg(f"/onchain/wallets/{w}/balances?networks=solana&token_type=non_native&per_page=100").get("data") or {}).get("attributes", {}).get("balances") or []
    rows = []
    for x in sorted(b, key=lambda x: -float(x.get("value_usd") or 0)):
        v = float(x.get("value_usd") or 0)
        if x["address"] in SKIP or v < 5 or len(rows) >= 12: continue
        raw = x.get("balance_raw"); q = http(f"https://api.jup.ag/swap/v2/order?inputMint={x['address']}&outputMint={USDC}&amount={raw}&slippageBps=5000"); time.sleep(.6)
        got = int(q["outAmount"]) / 1e6 if q.get("outAmount") else 0.0
        rows.append([x["symbol"], round(v, 2), round(got, 2), bool(q.get("outAmount"))])
    S["wallets"][w] = rows; json.dump(S, open(OUT, "w"))
W = {w: r for w, r in S["wallets"].items() if r}
print(len(S["wallets"]), "wallets read,", len(W), "hold coins worth $5+ (not SOL or dollars)")
paper = sum(x[1] for r in W.values() for x in r); real = sum(min(x[2], x[1] * 1.05) for r in W.values() for x in r); H = [x for r in W.values() for x in r]
print(f"{len(H)} holdings: shown ${paper:,.0f}, a live offer ${real:,.0f} ({real / paper:.0%}) | can't be sold at all: {sum(not x[3] for x in H)} ({sum(not x[3] for x in H) / len(H):.0%}) | sell for under half: {sum(x[2] < x[1] / 2 for x in H) / len(H):.0%}")
r = [sum(min(x[2], x[1] * 1.05) for x in h) / sum(x[1] for x in h) for h in W.values()]
print(f"typical wallet gets {st.median(r):.0%} of what it's shown; wallets with at least one coin nobody will buy: {sum(any(not x[3] for x in h) for h in W.values())} of {len(W)}")
for w, h in list(W.items())[:6]: print("  ", [(s[:8], v, g) for s, v, g, ok in h][:6])
