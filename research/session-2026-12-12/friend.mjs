// A friend's wallet for testing and filming "Split the bill": a devnet-only test wallet on the PC that pays a Solana Pay SOL link
// exactly as a wallet would (transfer to the recipient with the link's reference keys, memo before it). Play money only: it
// refuses anything but devnet. Its key lives in CC/.secrets/price-lens-devnet-friend.json (made on first use; never printed).
//   node friend.mjs address
//   node friend.mjs pay "solana:<recipient>?amount=..&reference=..&memo=.."
import fs from "node:fs";
import { Connection, Keypair, PublicKey, SystemProgram, Transaction, TransactionInstruction, LAMPORTS_PER_SOL, sendAndConfirmTransaction, clusterApiUrl } from "@solana/web3.js";

const KEY = "C:/Users/abrah/Desktop/CC/.secrets/price-lens-devnet-friend.json";
const devnet = new Connection(clusterApiUrl("devnet"), "confirmed");
const MEMO = new PublicKey("MemoSq4gqABAXKb96qnH8TyNcmTAZ5MkSrXVaw5DRrd");
function friend() {
  if (!fs.existsSync(KEY)) {
    const k = Keypair.generate();
    fs.writeFileSync(KEY, JSON.stringify({ note: "Price Lens devnet test friend (split the bill), Dec 12 2026. Devnet play money only.", address: k.publicKey.toBase58(), secret: Array.from(k.secretKey) }, null, 1));
  }
  return Keypair.fromSecretKey(Uint8Array.from(JSON.parse(fs.readFileSync(KEY, "utf8")).secret));
}
const [cmd, link] = process.argv.slice(2);
const me = friend();
if (cmd === "address") {
  console.log(me.publicKey.toBase58(), (await devnet.getBalance(me.publicKey)) / LAMPORTS_PER_SOL, "devnet SOL");
} else if (cmd === "pay") {
  const u = new URL(link.replace(/^solana:/, "solana://"));
  if (u.searchParams.get("spl-token")) throw new Error("SOL links only");
  const to = new PublicKey(u.hostname || u.pathname.replace(/^\/+/, ""));
  const lamports = Math.round(Number(u.searchParams.get("amount")) * LAMPORTS_PER_SOL);
  const pay = SystemProgram.transfer({ fromPubkey: me.publicKey, toPubkey: to, lamports });
  for (const r of u.searchParams.getAll("reference")) pay.keys.push({ pubkey: new PublicKey(r), isSigner: false, isWritable: false });
  const tx = new Transaction();
  const memo = u.searchParams.get("memo");
  if (memo) tx.add(new TransactionInstruction({ programId: MEMO, keys: [], data: Buffer.from(memo, "utf8") }));
  tx.add(pay);
  const sig = await sendAndConfirmTransaction(devnet, tx, [me], { commitment: "confirmed" });
  console.log("paid", lamports / LAMPORTS_PER_SOL, "SOL to", to.toBase58(), "https://solscan.io/tx/" + sig + "?cluster=devnet");
} else console.log("usage: node friend.mjs address | pay <solana: link>");
