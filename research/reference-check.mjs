// Checks the app's Solana Pay transaction (a memo, then a SOL transfer carrying two shop references) against the same payment
// built by Solana's own JavaScript library. The two may list accounts in a different order, so this compares what each
// instruction does: its program, its accounts with their signer and writable flags, and its data.
// usage: node reference-check.mjs <the app's transaction, base58>   (run where @solana/web3.js and bs58 are installed)
import { PublicKey, SystemProgram, Transaction, TransactionInstruction } from "@solana/web3.js";
import bs58m from "bs58";
const bs58 = bs58m.default ?? bs58m;
const from = new PublicKey("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV"), to = new PublicKey("9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM");
const refs = ["5EnybWxyNQAPa7tMHWhRwWu6SXfJGwkSdPj4QRoytN4f", "792DTZe3BZL3aYHUrbNwfZtu2gF6BDwB7H8q7pJzxwhW"].map((k) => new PublicKey(k));
const memo = new TransactionInstruction({ programId: new PublicKey("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"), keys: [], data: Buffer.from("Order 42", "utf8") });
const pay = SystemProgram.transfer({ fromPubkey: from, toPubkey: to, lamports: 500_000_000 });
pay.keys.push(...refs.map((pubkey) => ({ pubkey, isSigner: false, isWritable: false }))); // how Solana Pay's own library adds references
const theirs = new Transaction({ feePayer: from, recentBlockhash: "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N" }).add(memo, pay);
const ours = Transaction.from(bs58.decode(process.argv[2]));
const view = (t) => JSON.stringify({ payer: t.feePayer?.toBase58(), blockhash: t.recentBlockhash, signatures: t.signatures.length,
  ix: t.instructions.map((i) => ({ program: i.programId.toBase58(), keys: i.keys.map((k) => [k.pubkey.toBase58(), k.isSigner, k.isWritable]), data: i.data.toString("hex") })) }, null, 1);
const a = view(ours), b = view(Transaction.from(theirs.serialize({ requireAllSignatures: false, verifySignatures: false })));
console.log(a === b ? "SAME: memo, transfer, references, flags and data all match @solana/web3.js" : "DIFFERENT\nours:\n" + a + "\nweb3.js:\n" + b);
process.exit(a === b ? 0 : 1);
