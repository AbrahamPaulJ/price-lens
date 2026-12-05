// The tap: gives a wallet a little devnet SOL (play money) so anyone can try paying in Price Lens.
// The server limits it to once an hour per wallet and 80 gifts a day, and it is devnet only, so nothing of value can leave it.

const A58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
export const GIFT = 50_000_000; // 0.05 SOL: enough for a test payment and its fee
const decode = (s: string) => { let n = 0n; for (const c of s) { const i = A58.indexOf(c); if (i < 0) throw new Error("bad address"); n = n * 58n + BigInt(i); } const b: number[] = []; while (n > 0n) { b.unshift(Number(n & 255n)); n >>= 8n; } for (const c of s) { if (c !== "1") break; b.unshift(0); } return new Uint8Array(b); };
const shortVec = (n: number) => { const o: number[] = []; for (;;) { const b = n & 0x7f; n >>>= 7; if (!n) { o.push(b); return o; } o.push(b | 0x80); } };

/** The message of a SOL transfer, in Solana's format. Same layout as the app's Pay.transfer. */
export function message(from: Uint8Array, to: Uint8Array, lamports: number, blockhash: Uint8Array): Uint8Array {
  const data = new Uint8Array(12); data[0] = 2; new DataView(data.buffer).setBigUint64(4, BigInt(lamports), true);
  return new Uint8Array([1, 0, 1, ...shortVec(3), ...from, ...to, ...new Uint8Array(32), ...blockhash, ...shortVec(1), 2, ...shortVec(2), 0, 1, ...shortVec(12), ...data]);
}
const b64u = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

/** Signs a gift of devnet SOL to `address`. The phone sends it to Solana itself, because Solana's public devnet service refuses Cloudflare's servers.
 *  `secret`: the tap's 64-byte key as a JSON array (the first 32 bytes are the seed, the last 32 the address). `blockhash`: a recent one, from the phone. */
export async function gift(secret: string, address: string, blockhash: string): Promise<string> {
  const to = decode(address), hash = decode(blockhash);
  if (to.length !== 32 || hash.length !== 32) throw new Error("bad address or blockhash");
  const k = new Uint8Array(JSON.parse(secret)), seed = k.slice(0, 32), from = k.slice(32);
  const key = await crypto.subtle.importKey("jwk", { kty: "OKP", crv: "Ed25519", d: b64u(seed), x: b64u(from) }, { name: "Ed25519" }, false, ["sign"]);
  const m = message(from, to, GIFT, hash), sig = new Uint8Array(await crypto.subtle.sign("Ed25519", key, m));
  return btoa(String.fromCharCode(...shortVec(1), ...sig, ...m));
}
