// Who paid the Dec 6 devnet test payment (reference 5Enyb...): its fee payer is the phone's Fake Wallet.
// Also lists the tap's recent gifts, as a cross-check. Devnet only, reads nothing secret.
import { Connection, PublicKey, clusterApiUrl } from "@solana/web3.js";
const c = new Connection(clusterApiUrl("devnet"), "confirmed");
for (const ref of ["5EnybWxyNQAPa7tMHWhRwWu6SXfJGwkSdPj4QRoytN4f"]) {
  for (const s of await c.getSignaturesForAddress(new PublicKey(ref))) {
    const tx = await c.getParsedTransaction(s.signature, { maxSupportedTransactionVersion: 0 });
    const keys = tx.transaction.message.accountKeys;
    console.log(new Date(s.blockTime * 1000).toISOString(), "fee payer", keys[0].pubkey.toBase58(), "memo", s.memo ?? "");
  }
}
const tap = new PublicKey("7AET6qAYRKBrzaNWK5ptVdwm9iumuH4tXsF5Y8pxjViG"), seen = {};
for (const s of await c.getSignaturesForAddress(tap, { limit: 40 })) {
  const tx = await c.getParsedTransaction(s.signature, { maxSupportedTransactionVersion: 0 });
  for (const i of tx?.transaction.message.instructions ?? []) if (i.parsed?.type === "transfer" && i.parsed.info.source === tap.toBase58()) {
    const d = i.parsed.info.destination; seen[d] = (seen[d] ?? 0) + 1;
  }
}
console.log("tap gifts by recipient (last 40 tx):", seen);
