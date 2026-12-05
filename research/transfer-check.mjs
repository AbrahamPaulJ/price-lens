// The same SOL transfer, made by Solana's own JavaScript library, so the app's hand-made transaction can be compared byte for byte.
import { PublicKey, SystemProgram, Transaction } from "@solana/web3.js";
import bs58 from "bs58";
const from = new PublicKey("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV"), to = new PublicKey("9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM");
const t = new Transaction({ feePayer: from, recentBlockhash: "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N" }).add(SystemProgram.transfer({ fromPubkey: from, toPubkey: to, lamports: 74_100_000 }));
console.log(bs58.default ? bs58.default.encode(t.serialize({ requireAllSignatures: false, verifySignatures: false })) : bs58.encode(t.serialize({ requireAllSignatures: false, verifySignatures: false })));
