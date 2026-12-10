// The USDC payments Price Lens builds by hand (Pay.tokenTransfer), made here by Solana's own JavaScript libraries, so the
// app's bytes can be compared byte for byte (PricesTest's TokenPayTest vectors come from this script).
// usage: node token-check.mjs            prints the associated token accounts and the three transactions, base58
//        node token-check.mjs sort       checks Price Lens's account order against web3.js's localeCompare on random addresses
// (run where @solana/web3.js 1.x, @solana/spl-token 0.4 and bs58 are installed)
import { Keypair, PublicKey, Transaction, TransactionInstruction } from "@solana/web3.js";
import { createTransferCheckedInstruction, getAssociatedTokenAddressSync, TOKEN_2022_PROGRAM_ID, TOKEN_PROGRAM_ID } from "@solana/spl-token";
import bs58m from "bs58";
const bs58 = bs58m.default ?? bs58m;

if (process.argv[2] === "sort") {
  // Price Lens orders accounts like web3.js: case-blind first (digits before letters), then lower case before upper case.
  const ours = (x, y) => { const a = x.toLowerCase(), b = y.toLowerCase(); if (a !== b) return a < b ? -1 : 1; for (let i = 0; i < x.length; i++) if (x[i] !== y[i]) return x[i] === x[i].toLowerCase() ? -1 : 1; return 0; };
  const opts = { localeMatcher: "best fit", usage: "sort", sensitivity: "variant", ignorePunctuation: false, numeric: false, caseFirst: "lower" };
  const keys = Array.from({ length: 4000 }, () => Keypair.generate().publicKey.toBase58());
  // Near-ties too: the same address with one letter's case flipped.
  keys.push(...keys.slice(0, 500).map((k) => { const i = [...k].findIndex((c) => /[a-km-zA-HJ-NP-Z]/.test(c) && c.toLowerCase() !== c.toUpperCase()); const c = k[i]; const f = c === c.toLowerCase() ? c.toUpperCase() : c.toLowerCase(); return "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz".includes(f) ? k.slice(0, i) + f + k.slice(i + 1) : k; }));
  let bad = 0, n = 0;
  for (let i = 0; i < keys.length; i++) for (let j = 0; j < 40; j++) { const a = keys[i], b = keys[(i * 7 + j * 13 + 1) % keys.length]; n++; if (Math.sign(ours(a, b)) !== Math.sign(a.localeCompare(b, "en", opts))) bad++; }
  console.log(`${n} pairs, ${bad} ordered differently`); process.exit(bad ? 1 : 0);
}

const F = new PublicKey("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV"), T = new PublicKey("9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM");
const USDC = new PublicKey("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"), DEV = new PublicKey("4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU");
const HASH = "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N";
const refs = ["5EnybWxyNQAPa7tMHWhRwWu6SXfJGwkSdPj4QRoytN4f", "792DTZe3BZL3aYHUrbNwfZtu2gF6BDwB7H8q7pJzxwhW"].map((k) => new PublicKey(k));
const ata = (o, m, p = TOKEN_PROGRAM_ID) => getAssociatedTokenAddressSync(m, o, false, p).toBase58();
console.log("ata F USDC", ata(F, USDC)); console.log("ata T USDC", ata(T, USDC));
console.log("ata F DEV", ata(F, DEV)); console.log("ata T DEV", ata(T, DEV));
console.log("ata F USDC 2022", ata(F, USDC, TOKEN_2022_PROGRAM_ID));

// As @solana/pay's createTransfer does it: a memo first, then transfer_checked with the references added as read-only accounts.
const build = (mint, units, decimals, program, withRefs, memo) => {
  const pay = createTransferCheckedInstruction(getAssociatedTokenAddressSync(mint, F, false, program), mint, getAssociatedTokenAddressSync(mint, T, false, program), F, units, decimals, [], program);
  if (withRefs) pay.keys.push(...refs.map((pubkey) => ({ pubkey, isSigner: false, isWritable: false })));
  const t = new Transaction({ feePayer: F, recentBlockhash: HASH });
  if (memo) t.add(new TransactionInstruction({ programId: new PublicKey("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"), keys: [], data: Buffer.from(memo, "utf8") }));
  t.add(pay);
  return bs58.encode(t.serialize({ requireAllSignatures: false, verifySignatures: false }));
};
console.log("tx plain", build(USDC, 1_500_000n, 6, TOKEN_PROGRAM_ID, false, null));
console.log("tx shop", build(DEV, 4_200_000n, 6, TOKEN_PROGRAM_ID, true, "Order 42"));
console.log("tx 2022", build(USDC, 1n, 6, TOKEN_2022_PROGRAM_ID, false, null));
