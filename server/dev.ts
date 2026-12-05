// npm run dev: the same server on this PC, port 8793, reachable from a phone on the same network or Tailscale.
import { existsSync, readFileSync } from "node:fs";
import { createServer } from "node:http";
import { api, client } from "./src/api.ts";
import { cache } from "./src/worker.ts";

const key = process.env.COINGECKO_API_KEY || (existsSync(".env") ? readFileSync(".env", "utf8").match(/^COINGECKO_API_KEY=(.+)$/m)?.[1].trim() : undefined);
if (!key) throw new Error("Add COINGECKO_API_KEY to .env");
// The tap's devnet key stays in the secrets folder, never in the repo.
const tap = existsSync(process.env.TAP_FILE ?? "") ? JSON.stringify(JSON.parse(readFileSync(process.env.TAP_FILE!, "utf8")).secret) : undefined;
const port = Number(process.env.PORT ?? 8793);
createServer(async (req, res) => {
  const r = await api(new URL(req.url ?? "/", `http://localhost:${port}`), client(key), cache, tap);
  res.writeHead(r.status, { "content-type": "application/json; charset=utf-8" }).end(await r.text());
}).listen(port, "0.0.0.0", () => console.log(`Price Lens server on port ${port}`));
