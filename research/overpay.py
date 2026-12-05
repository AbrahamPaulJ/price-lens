"""Do people on Solana pay more than they need to? For busy coins traded in more than one pool: each purchase's price against the cheapest pool's
typical price in the same minute. Rule fixed before looking (Dec 5, 16:05 Adelaide): a purchase of $50 or more 'overpaid' when it paid 1% or more above that."""
import json, os, statistics as st, sys, time, urllib.request
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
sys.stdout.reconfigure(encoding="utf-8")
H = {"x-cg-pro-api-key": os.environ["COINGECKO_API_KEY"], "User-Agent": "research"}
def get(p):
    for n in range(5):
        try: return json.load(urllib.request.urlopen(urllib.request.Request("https://pro-api.coingecko.com/api/v3" + p, headers=H), timeout=60))
        except Exception: time.sleep(2 * n + 1)
    return {}
STEADY = {"So11111111111111111111111111111111111111112", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB"}
tokens = {}
for pg in (1, 2, 3):
    for p in get(f"/onchain/pools/megafilter?networks=solana&sort=h24_volume_usd_desc&reserve_in_usd_min=50000&tx_count_min=500&page={pg}").get("data", []):
        t = p["relationships"]["base_token"]["data"]["id"].split("_", 1)[1]
        if t not in STEADY: tokens.setdefault(t, p["attributes"]["name"].split(" /")[0])
def one(t):
    now = int(time.time()); T = []; cur = ""
    for pg in range(6):
        d = get(f"/onchain/networks/solana/tokens/{t}/trades/range?from={now - 3 * 3600}&to={now}&per_page=300" + (f"&cursor={cur}" if cur else ""))
        T += [x["attributes"] for x in d.get("data") or []]; cur = (d.get("meta") or {}).get("next_cursor")
        if not cur: break
    return t, T
out = []; per = {}
with ThreadPoolExecutor(6) as x:
    for t, T in x.map(one, list(tokens)[:45]):
        pools = {a["pool_address"] for a in T if a.get("pool_address")}
        if len(pools) < 2: continue
        m = defaultdict(lambda: defaultdict(list))
        for a in T:
            if a["to_token_address"] == t and a.get("price_to_in_usd"): m[a["block_timestamp"][:16]][a["pool_address"]].append(float(a["price_to_in_usd"]))
        o = []
        for a in T:
            if a["to_token_address"] != t or float(a["volume_in_usd"] or 0) < 50 or not a.get("price_to_in_usd"): continue
            others = [st.median(v) for k, v in m[a["block_timestamp"][:16]].items() if k != a["pool_address"]]
            if not others: continue
            o.append((float(a["price_to_in_usd"]) / min(others) - 1, float(a["volume_in_usd"])))
        if o: per[tokens[t]] = (len(pools), len(o), sum(x[0] >= .01 for x in o) / len(o)); out += o
print(len(per), "coins with buys in 2+ pools in the same minute,", len(out), "purchases of $50+")
if out:
    over = [x for x in out if x[0] >= .01]; print(f"paid 1%+ more than the cheapest other pool that minute: {len(over)} ({len(over) / len(out):.0%}); typical extra {st.median(x[0] for x in over):.1%}; extra dollars {sum(x[0] * x[1] for x in over):,.0f} on ${sum(x[1] for x in over):,.0f}")
    print(f"2%+: {sum(x[0] >= .02 for x in out) / len(out):.0%} | 5%+: {sum(x[0] >= .05 for x in out) / len(out):.0%} | paid less than the cheapest other pool: {sum(x[0] < 0 for x in out) / len(out):.0%}")
    for k, v in sorted(per.items(), key=lambda kv: -kv[1][2])[:15]: print(f"  {k[:14]:15} pools {v[0]:2} buys {v[1]:5} overpaid {v[2]:.0%}")
