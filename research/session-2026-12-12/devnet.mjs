// Devnet helper for the Dec 12 filming session (play money only; it refuses any RPC but devnet).
//   node devnet.mjs setup            make the demo shop wallet (once), give it devnet SOL from the tap, open its devnet USDC account
//   node devnet.mjs status [addr]    SOL and devnet USDC of the shop (and of addr)
//   node devnet.mjs fund <addr> [usdc] [sol]   the shop sends devnet USDC (default 3) and the tap devnet SOL (default 0.05) to addr
//   node devnet.mjs ref <reference> [mainnet]  find the payment that carries this Solana Pay reference
//   node devnet.mjs newref           a fresh reference key (public, safe to print)
// Keys: the tap  C:/Users/abrah/Desktop/CC/.secrets/price-lens-devnet-tap.json (devnet only)
//       the shop C:/Users/abrah/Desktop/CC/.secrets/price-lens-demo-shop.json (created here; the same address is the payee on mainnet)
// Never prints a secret key.
import fs from "node:fs";
import { Connection, Keypair, PublicKey, SystemProgram, Transaction, LAMPORTS_PER_SOL, sendAndConfirmTransaction, clusterApiUrl } from "@solana/web3.js";
import { getAssociatedTokenAddressSync, createAssociatedTokenAccountIdempotentInstruction, createTransferCheckedInstruction, getAccount } from "@solana/spl-token";

const SECRETS = "C:/Users/abrah/Desktop/CC/.secrets/";
const TAP = SECRETS + "price-lens-devnet-tap.json", SHOP = SECRETS + "price-lens-demo-shop.json";
const USDC_DEV = new PublicKey("4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU"); // Circle's devnet USDC, 6 decimals
const devnet = new Connection(clusterApiUrl("devnet"), "confirmed");
const mainnet = new Connection(clusterApiUrl("mainnet-beta"), "confirmed");

const load = (f) => Keypair.fromSecretKey(Uint8Array.from(JSON.parse(fs.readFileSync(f, "utf8")).secret));
function shop() {
  if (!fs.existsSync(SHOP)) {
    const k = Keypair.generate();
    fs.writeFileSync(SHOP, JSON.stringify({ note: "Price Lens demo shop (Corner Cafe) for the Dec 12 2026 filming. Devnet: receives test USDC. Mainnet: receives Abraham's ~US$0.20 real SOL test payment, his to sweep back.", address: k.publicKey.toBase58(), secret: Array.from(k.secretKey) }, null, 1));
    console.log("created the demo shop wallet:", k.publicKey.toBase58());
  }
  return load(SHOP);
}
async function usdc(owner) {
  try { const a = await getAccount(devnet, getAssociatedTokenAddressSync(USDC_DEV, owner)); return { open: true, amount: Number(a.amount) / 1e6, frozen: a.isFrozen }; }
  catch { return { open: false, amount: 0 }; }
}
async function status(pk, label) {
  const sol = (await devnet.getBalance(pk)) / LAMPORTS_PER_SOL, u = await usdc(pk);
  console.log(`${label} ${pk.toBase58()}: ${sol} devnet SOL, devnet USDC account ${u.open ? "open" + (u.frozen ? " (FROZEN)" : "") : "NOT open"}, ${u.amount} USDC`);
}

const [cmd, a1, a2, a3] = process.argv.slice(2);
if (cmd === "setup") {
  const s = shop(), tap = load(TAP);
  if ((await devnet.getBalance(s.publicKey)) < 0.02 * LAMPORTS_PER_SOL) {
    const sig = await sendAndConfirmTransaction(devnet, new Transaction().add(SystemProgram.transfer({ fromPubkey: tap.publicKey, toPubkey: s.publicKey, lamports: 0.05 * LAMPORTS_PER_SOL })), [tap]);
    console.log("tap -> shop 0.05 devnet SOL:", sig);
  }
  if (!(await usdc(s.publicKey)).open) {
    const sig = await sendAndConfirmTransaction(devnet, new Transaction().add(createAssociatedTokenAccountIdempotentInstruction(s.publicKey, getAssociatedTokenAddressSync(USDC_DEV, s.publicKey), s.publicKey, USDC_DEV)), [s]);
    console.log("opened the shop's devnet USDC account:", sig);
  }
  await status(s.publicKey, "shop"); await status(tap.publicKey, "tap");
} else if (cmd === "status") {
  await status(shop().publicKey, "shop"); if (a1) await status(new PublicKey(a1), "addr");
} else if (cmd === "fund") {
  const s = shop(), tap = load(TAP), to = new PublicKey(a1), amt = Number(a2 ?? 3), sol = Number(a3 ?? 0.05);
  if (sol > 0 && (await devnet.getBalance(to)) < 0.02 * LAMPORTS_PER_SOL)
    console.log("tap -> addr devnet SOL:", await sendAndConfirmTransaction(devnet, new Transaction().add(SystemProgram.transfer({ fromPubkey: tap.publicKey, toPubkey: to, lamports: Math.round(sol * LAMPORTS_PER_SOL) })), [tap]));
  if (amt > 0) {
    const ata = getAssociatedTokenAddressSync(USDC_DEV, to);
    const tx = new Transaction().add(createAssociatedTokenAccountIdempotentInstruction(s.publicKey, ata, to, USDC_DEV),
      createTransferCheckedInstruction(getAssociatedTokenAddressSync(USDC_DEV, s.publicKey), USDC_DEV, ata, s.publicKey, BigInt(Math.round(amt * 1e6)), 6));
    console.log(`shop -> addr ${amt} devnet USDC:`, await sendAndConfirmTransaction(devnet, tx, [s]));
  }
  await status(s.publicKey, "shop"); await status(to, "addr");
} else if (cmd === "ref") {
  const c = a2 === "mainnet" ? mainnet : devnet, sigs = await c.getSignaturesForAddress(new PublicKey(a1));
  if (!sigs.length) console.log("no payment carries this reference yet");
  for (const x of sigs) console.log(x.signature, x.err ? "FAILED" : "ok", x.confirmationStatus, x.memo ?? "", `https://solscan.io/tx/${x.signature}${a2 === "mainnet" ? "" : "?cluster=devnet"}`);
} else if (cmd === "newref") {
  console.log(Keypair.generate().publicKey.toBase58());
} else console.log("usage: setup | status [addr] | fund <addr> [usdc] [sol] | ref <reference> [mainnet] | newref");
