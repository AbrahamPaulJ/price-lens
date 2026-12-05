package com.price_lens

import com.funkatronics.encoders.Base58
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PricesTest {
    private fun first(text: String, home: String = "aud") = Prices.read(text, home).first().let { it.amount to it.currency }

    @Test fun readsTheMoneyAndTheAmount() {
        assertEquals(6.5 to "aud", first("Flat white $6.50"))
        assertEquals(6.5 to "usd", first("Latte US$6.50"))
        assertEquals(12.9 to "eur", first("Pizza €12,90"))
        assertEquals(1234.56 to "eur", first("TV 1.234,56 €"))
        assertEquals(1200.0 to "jpy", first("ラーメン ¥1,200"))
        assertEquals(200.0 to "inr", first("Chai Rs 200"))
        assertEquals(15.0 to "aud", first("Total AUD 15"))
        assertEquals(49.99 to "usd", first("SALE 49.99 USD"))
        assertEquals(4.5 to "aud", first("Muffin 4.50", "aud")) // cents, so it's a price in the money of where you are
        assertTrue(Prices.read("Flat white $6.50", "aud").first().guessed); assertTrue(!Prices.read("Latte US$6.50", "aud").first().guessed)
    }

    @Test fun readsAMenuLineByLine() {
        // What the photo reader returned for the test card: prices on their own lines.
        val menu = "Corner Cafe\nFlat white\n\$6.50\nA\$ 5.20\n€12,90\n¥1,200\nRs 60\nSolana Pay, devnet: 0.02 SOL to Corner Cafe"
        assertEquals(setOf(6.5 to "aud", 5.2 to "aud", 12.9 to "eur", 1200.0 to "jpy", 60.0 to "inr"), Prices.read(menu, "aud").map { it.amount to it.currency }.toSet())
    }

    @Test fun skipsNumbersThatAreNotPrices() {
        assertTrue(Prices.read("Solana Pay, devnet: 0.02 SOL to Corner Cafe", "aud").isEmpty())
        assertEquals(listOf(12.9 to "eur"), Prices.read("Pizza €12,90 12,90", "aud").map { it.amount to it.currency })
        assertTrue(Prices.read("Table 12, open 7 days", "aud").isEmpty())
        assertEquals(1200.0, Prices.number("1,200")!!, 0.0)
        assertEquals(12.9, Prices.number("12,90")!!, 0.0)
        assertEquals(1234.56, Prices.number("1 234,56")!!, 0.0)
        assertEquals("usd", Prices.local(Locale.US)); assertEquals("aud", Prices.local(Locale("en", "AU")))
    }

    @Test fun readsSolanaPayCodes() {
        val a = Pay.parse("solana:7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV?amount=0.25&label=Corner%20Cafe&message=Latte")!!
        assertEquals("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", a.to); assertEquals(0.25, a.sol!!, 0.0); assertEquals("Corner Cafe", a.label)
        assertNull(Pay.parse("https://example.com")); assertNull(Pay.parse("solana:notanaddress"))
        assertEquals("solana:7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV?amount=0.0741&label=Price%20Lens", Pay.link("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", 0.0741, "Price Lens"))
    }

    @Test fun buildsATransferTheWayWeb3jsDoes() {
        // Same accounts, amount and blockhash as a transfer made with @solana/web3.js (see research/transfer-check.mjs).
        val tx = Pay.transfer("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM", 74_100_000, "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N")
        assertEquals(EXPECTED, Base58.encodeToString(tx))
    }
    @Test fun followsTheSolanaPayRules() {
        val to = "7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV"
        // Amounts are exact: no rounding on the way to lamports, and more than 9 decimals is a broken code.
        assertEquals(100_000_000L, Pay.parse("solana:$to?amount=0.1")!!.lamports)
        assertEquals(1L, Pay.parse("solana:$to?amount=0.000000001")!!.lamports)
        assertEquals(1_234_567_891L, Pay.parse("solana:$to?amount=1.234567891")!!.lamports)
        assertNull(Pay.parse("solana:$to?amount=0.0000000001")); assertNull(Pay.parse("solana:$to?amount=-1")); assertNull(Pay.parse("solana:$to?amount=abc"))
        // Shops add references (to find the payment) and a memo.
        val a = Pay.parse("solana:$to?amount=0.5&reference=$R1&reference=$R2&memo=Order%2042")!!
        assertEquals(listOf(R1, R2), a.reference); assertEquals("Order 42", a.memo)
        assertNull(Pay.parse("solana:$to?reference=nope")); assertNull(Pay.parse("solana:$to?reference=$R1&reference=$R1"))
    }

    @Test fun carriesTheShopsReferencesAndMemo() {
        // Checked against @solana/web3.js, which builds the same payment with its own account order (research/transfer-check.mjs).
        val tx = Pay.transfer("7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV", "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM", 500_000_000, "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N", listOf(R1, R2), "Order 42")
        java.io.File("build/reference-tx.txt").writeText(Base58.encodeToString(tx))
        assertEquals(WITH_REFERENCE, Base58.encodeToString(tx))
    }

    @Test fun findsTheSameSkrAccountAsSolanaMobilesPackage() {
        // From @solana-mobile/skr-domain 1.1.1: getSkrNameAddress("sal").
        assertEquals("6CC8Bne211AXmUjMFVT8HRNat65C3kP8xdwxW3prqoLb", Seekers.nameAccount("sal"))
        assertEquals("sal", Seekers.label(" Sal.skr ")); assertNull(Seekers.label("a.b.skr"))
        // The tap's SOL account, worked out the same way as on the server (an associated token account).
        assertEquals("3Jpj5SGuRsTwTHPpisscua8m6XiN9MrjLzSUwj4e6qWA", Seekers.pda(listOf(Base58.decode("F2bNmRtQD4xf6SMZvp2X9jn64VW6472e9P56MzX4m9a7"), Base58.decode("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"), Base58.decode("So11111111111111111111111111111111111111112")), "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"))
    }
    companion object {
        const val R1 = "5EnybWxyNQAPa7tMHWhRwWu6SXfJGwkSdPj4QRoytN4f"; const val R2 = "792DTZe3BZL3aYHUrbNwfZtu2gF6BDwB7H8q7pJzxwhW"
        const val WITH_REFERENCE = "2YnPHULpcK2z8wHd9HMPNWeD12BH1oru1TDxPoh5WebES7YS2VdHy9oahgxf8HPRKYR1QuPbbYRDtSNtQSegsRLnHfVDxW7aQtxQho25LxQRaPGDpbFo5ZaK6HWRNW7BzyCdWGBqUCEagVTX8kFJYyEkoyqM7cZ2ZwzYnVKUAArJ7GAbMp9vyf6P1YiNvCJcn9aVZPqchQTWu2jGL9ffUJStsgFhe2HjsVAesCETV1RrpZSWcyzmnTVw4fBif34LiMmBrTK7eewNtXqTLBHmJn2GQsaPAE64Kf1yZK55PJeHDozCb4jP2csNFA9pgykmrWXmjEefjReXxTgMLYDFXA2t4yBBtoYvjw2PRp3EFTUkRznapThZFugJw2fjJBAuoV6iVXy8QkNe6whJhEup7XUFHGBqGJ9QMDZ6zCouNuDFqRB4MhHGrUT19H"
        const val EXPECTED = "3md7BBV9wFjYGnMWcMNyAZcjca2HGfXWZkrU8vvho66z2sJMZFcx6HZdBiAddjo2kzgBv3uZoac3domBRjJJSXkbBvokxPLifzNHPHxCb4V7E9cbv2qzqcgwV8Qb4ALBtRhAj35WCCXN5k9E7J7DL2CodXLrFpmf9rTSDuxhZF2yePXmvnBfs1LQXEtcEHVxYXgUn5RsW77BY8poMenBBBM4q3wxbzn4vXW9Uy5eZypJcmDDH8HnXJWA3Xjg4wMX38FtHegHz1pQ5BzuUuHfsxopskqNACBdi4nrB" }
}
