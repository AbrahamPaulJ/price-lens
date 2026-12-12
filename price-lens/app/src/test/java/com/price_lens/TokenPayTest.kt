package com.price_lens

import com.funkatronics.encoders.Base58
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.net.InetSocketAddress

/** Paying Solana Pay codes that ask for USDC: reading the code, the coin check (CoinGecko on the main network, Price Lens's
 *  list on devnet), and the transfer, byte for byte what @solana/web3.js and @solana/spl-token build (research/token-check.mjs). */
class TokenPayTest {
    @Test fun readsACodeThatAsksForACoin() {
        val a = Pay.parse("solana:$T?amount=4.2&spl-token=$USDC&reference=$R1&label=Corner%20Cafe&memo=Order%2042")!!
        assertEquals(USDC, a.token); assertEquals(BigDecimal("4.2"), a.amount); assertNull(a.lamports) // not 4.2 SOL
        assertEquals(listOf(R1), a.reference); assertEquals("Order 42", a.memo); assertEquals("Corner Cafe", a.label); assertTrue(a.hasAmount)
        // No amount: the price comes from the camera.
        Pay.parse("solana:$T?spl-token=$USDC")!!.let { assertNull(it.amount); assertFalse(it.hasAmount) }
        // A SOL code is unchanged.
        Pay.parse("solana:$T?amount=0.5")!!.let { assertEquals(500_000_000L, it.lamports); assertNull(it.amount); assertNull(it.token) }
        // Broken coin codes are refused: not an address, the coin twice, the coin as the payee or a reference.
        assertNull(Pay.parse("solana:$T?amount=1&spl-token=USDC"))
        assertNull(Pay.parse("solana:$T?amount=1&spl-token=$USDC&spl-token=$DEV"))
        assertNull(Pay.parse("solana:$USDC?amount=1&spl-token=$USDC"))
        assertNull(Pay.parse("solana:$T?amount=1&spl-token=$USDC&reference=$USDC"))
        assertNull(Pay.parse("solana:$T?amount=-1&spl-token=$USDC"))
    }

    @Test fun amountsAreExactInTheCoinsOwnUnits() {
        assertEquals(1_500_000L, Tokens.units(BigDecimal("1.5"), 6))
        assertEquals(1L, Tokens.units(BigDecimal("0.000001"), 6))
        assertEquals(4_200_000L, Tokens.units(BigDecimal("4.200000000"), 6)) // trailing zeros are fine
        assertNull(Tokens.units(BigDecimal("0.0000001"), 6)) // more decimals than USDC has: never rounded
        assertNull(Tokens.units(BigDecimal.ZERO, 6))
    }

    @Test fun findsTheSameTokenAccountsAsSplToken() {
        // getAssociatedTokenAddressSync from @solana/spl-token 0.4 (research/token-check.mjs).
        assertEquals("42JrewdefrETKYFymk8F8FCtJSxLpQQjSyLb4GwueWHG", Tokens.ata(F, USDC))
        assertEquals("FGETo8T8wMcN2wCjav8VK6eh3dLk63evNDPxzLSJra8B", Tokens.ata(T, USDC))
        assertEquals("CLTcs7gP4PLPaU5uLQ7oCsgAhXg9aQHXfM5rXkyXWZqi", Tokens.ata(F, DEV))
        assertEquals("HwpBSwuyVKJi7d9kqqNexc54MS9i4BEDKDVDLeUVjZm8", Tokens.ata(T, DEV))
        assertEquals("75VSG8iHiZjUrZTtot9UMsM86UhBQngsovpibG9Bw4qz", Tokens.ata(F, USDC, Tokens.TOKEN_2022))
    }

    @Test fun transferCheckedCarriesTheAmountAndTheDecimals() {
        val ix = Pay.transferChecked("S", USDC, "D", F, 1_500_000, 6)
        // 12 = transfer_checked, then 1,500,000 = 0x16E360 as 8 little-endian bytes, then 6 decimals.
        assertArrayEquals(byteArrayOf(12, 0x60, 0xE3.toByte(), 0x16, 0, 0, 0, 0, 0, 6), ix.data)
        assertEquals(Tokens.TOKEN, ix.program)
        assertEquals(listOf(Triple("S", false, true), Triple(USDC, false, false), Triple("D", false, true), Triple(F, true, false)), ix.keys)
        val big = Pay.transferChecked("S", USDC, "D", F, Long.MAX_VALUE, 9, Tokens.TOKEN_2022, listOf(R1))
        assertArrayEquals(byteArrayOf(12, -1, -1, -1, -1, -1, -1, -1, 0x7f, 9), big.data)
        assertEquals(Tokens.TOKEN_2022, big.program); assertEquals(Triple(R1, false, false), big.keys.last())
    }

    @Test fun buildsTheUsdcPaymentTheWaySplTokenDoes() {
        assertEquals(TX_PLAIN, Base58.encodeToString(Pay.tokenTransfer(F, T, USDC, 6, 1_500_000, HASH)))
        // A shop's code: the memo first, the references on the transfer, Circle's devnet USDC.
        assertEquals(TX_SHOP, Base58.encodeToString(Pay.tokenTransfer(F, T, DEV, 6, 4_200_000, HASH, listOf(R1, R2), "Order 42")))
        assertEquals(TX_2022, Base58.encodeToString(Pay.tokenTransfer(F, T, USDC, 6, 1, HASH, program = Tokens.TOKEN_2022)))
        // The header: one signer (the payer, also the coin's owner), no read-only signers, then the read-only accounts.
        val tx = Pay.tokenTransfer(F, T, USDC, 6, 1_500_000, HASH)
        assertEquals(1, tx[0].toInt()); assertArrayEquals(byteArrayOf(1, 0, 2), tx.copyOfRange(65, 68))
        assertArrayEquals(Base58.decode(F), tx.copyOfRange(69, 101)) // the payer first
    }

    @Test fun ordersAccountsLikeWeb3js() {
        val sorted = listOf("b", "B", "a", "9", "Ab", "aB", "ab").sortedWith(Pay.ORDER)
        assertEquals(listOf("9", "a", "ab", "aB", "Ab", "b", "B"), sorted)
    }

    @Test fun devnetChecksTheListAndSaysSo() {
        val ok = Tokens.judge(DEV, mainnet = false, listed = null)
        assertTrue(ok.ok); assertEquals(6, ok.decimals); assertEquals("Price Lens's devnet list", ok.by); assertTrue(ok.say.contains("CoinGecko only covers Solana's main network"))
        Tokens.judge(USDC, mainnet = false, listed = null).let { assertFalse(it.ok); assertTrue(it.say.contains("Switch to real money")) }
        Tokens.judge(T, mainnet = false, listed = null).let { assertFalse(it.ok); assertTrue(it.say.contains("only pays Circle's test USDC")) }
        Tokens.judge(DEV, mainnet = true, listed = null).let { assertFalse(it.ok); assertTrue(it.say.contains("Switch to devnet")) }
    }

    @Test fun mainnetAsksCoinGeckoThroughOurServer() = runBlocking {
        // A stand-in for our server's /api/token, answering as the real one did on 2026-12-11 (server/test/token.test.ts covers the server side).
        val answers = mapOf(
            USDC to """{"address":"$USDC","listed":true,"name":"USD Coin","symbol":"USDC","decimals":6,"coingecko_coin_id":"usd-coin","coin_address":"$USDC","price_usd":1.0001069228,"freeze_authority":"yes"}""",
            COPY to """{"address":"$COPY","listed":true,"name":"USDC-SOL","symbol":"USDC-SOL","decimals":6,"coingecko_coin_id":null,"coin_address":null,"price_usd":1.0010016398,"freeze_authority":null}""",
            // A copy that even claims CoinGecko's coin id, at another address: the listed address decides.
            CLAIM to """{"address":"$CLAIM","listed":true,"name":"USD Coin","symbol":"USDC","decimals":6,"coingecko_coin_id":"usd-coin","coin_address":"$USDC","price_usd":1.0,"freeze_authority":null}""",
            BONK to """{"address":"$BONK","listed":true,"name":"Bonk","symbol":"BONK","decimals":5,"coingecko_coin_id":"bonk","coin_address":"$BONK","price_usd":0.00001,"freeze_authority":"no"}""",
            NONE to """{"address":"$NONE","listed":false}""",
            NODEC to """{"address":"$NODEC","listed":true,"name":"USD Coin","symbol":"USDC","decimals":null,"coingecko_coin_id":"usd-coin","coin_address":"$NODEC","price_usd":1.0,"freeze_authority":null}""",
        )
        val asked = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/token") { x ->
                val m = x.requestURI.query.substringAfter("address="); asked += m
                val (code, body) = answers[m]?.let { 200 to it } ?: (502 to """{"error":"CoinGecko didn't answer. Try again in a minute."}""")
                val b = body.toByteArray(); x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            Tokens.check(USDC, true, base).let { assertTrue(it.say, it.ok); assertEquals(6, it.decimals); assertEquals("CoinGecko", it.by); assertEquals("USDC", it.symbol) }
            Tokens.check(COPY, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("called USDC-SOL, but it is not the USD Coin CoinGecko lists")) }
            Tokens.check(CLAIM, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("not the USD Coin CoinGecko lists")) }
            Tokens.check(BONK, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("SOL or USDC for now")) }
            Tokens.check(NONE, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("CoinGecko doesn't know")) }
            // An answer that calls another address USD Coin (our server made to lie): CoinGecko's answer and the address Price Lens knows must agree.
            Tokens.check(NODEC, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("The two must agree")) }
            // CoinGecko down (our server answers 502): refused, never paid unchecked.
            Tokens.check(DOWN, true, base).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("couldn't be asked")) }
            // Devnet never asks the server.
            val before = asked.size; assertTrue(Tokens.check(DEV, false, base).ok); assertEquals(before, asked.size)
        } finally { server.stop(0) }
    }

    @Test fun theAnswerMustAgreeWithTheAddressPriceLensKnows() {
        fun usdc(address: String, decimals: Int? = 6, coin: String? = address) = Listed(address, true, "USD Coin", "USDC", decimals, "usd-coin", coin, 1.0, null)
        assertTrue(Tokens.judge(USDC, true, usdc(USDC)).ok)
        // A lying answer: a dearer coin (8 decimals, as on Solana) presented as CoinGecko's USD Coin at its own address.
        Tokens.judge(BONK, true, usdc(BONK, 8)).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("The two must agree")) }
        // An answer about another address than the one asked.
        Tokens.judge(BONK, true, usdc(USDC)).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("another address")) }
        // The real address, but no decimals or absurd ones: the amount can't be checked.
        Tokens.judge(USDC, true, usdc(USDC, null)).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("decimals")) }
        Tokens.judge(USDC, true, usdc(USDC, 77)).let { assertFalse(it.ok); assertTrue(it.say, it.say.contains("77 decimals")) }
        // CoinGecko no longer lists that address for usd-coin: refused.
        assertFalse(Tokens.judge(USDC, true, usdc(USDC, coin = CLAIM)).ok); assertFalse(Tokens.judge(USDC, true, usdc(USDC, coin = null)).ok)
    }

    @Test fun aCheckOnlyCountsForItsOwnNetwork() {
        val dev = Tokens.judge(DEV, false, null); val real = Tokens.judge(USDC, true, Listed(USDC, true, "USD Coin", "USDC", 6, "usd-coin", USDC, 1.0, null))
        assertTrue(Tokens.forNetwork(dev, false)); assertFalse(Tokens.forNetwork(dev, true))
        assertTrue(Tokens.forNetwork(real, true)); assertFalse(Tokens.forNetwork(real, false))
    }

    @Test fun turnsACameraPriceIntoExactUnitsOrNothing() {
        assertEquals(4_500_000L, Tokens.unitsFor(4.5, 1.0, 6))
        assertEquals(4_499_550L, Tokens.unitsFor(4.5, 1.0001, 6)) // 4.49955004..., to the nearest unit
        assertEquals(2_947_341L, Tokens.unitsFor(4.5, 1.5268, 6)) // A$4.50 at A$1.5268 a USDC
        assertNull(Tokens.unitsFor(4.5, null, 6)); assertNull(Tokens.unitsFor(4.5, 0.0, 6)); assertNull(Tokens.unitsFor(4.5, -1.0, 6))
        assertNull(Tokens.unitsFor(4.5, Double.NaN, 6)); assertNull(Tokens.unitsFor(Double.POSITIVE_INFINITY, 1.0, 6)); assertNull(Tokens.unitsFor(0.0, 1.0, 6))
        assertNull(Tokens.unitsFor(0.0000001, 1.0, 6)) // rounds to nothing: no payment
        assertNull(Tokens.unitsFor(1e30, 1.0, 6)) // more than 64 bits can hold: never cut short
        assertNull(Tokens.unitsFor(4.5, 1e-300, 6))
    }

    @Test fun brokenCodesAreRefusedNotCrashed() {
        // Each of these used to throw (and the camera reads whatever is put in front of it), or was read against the Solana Pay rules.
        assertNull(Pay.parse("solana:$T?amount=99999999999999999999")) // more SOL than lamports can count
        assertNull(Pay.parse("solana:$T?amount=1&label=%zz")); assertNull(Pay.parse("solana:$T?amount=1&memo=%"))
        assertNull(Pay.parse("solana:$T?amount=1e3")); assertNull(Pay.parse("solana:$T?amount=1e3&spl-token=$USDC")) // no exponents
        assertNull(Pay.parse("solana:$T?amount=%2B1")); assertNull(Pay.parse("solana:$T?amount=0x10")); assertNull(Pay.parse("solana:$T?amount=1%200"))
        // Still read: a whole number, a leading dot, a trailing dot, and the most SOL that fits.
        assertEquals(1_000_000_000L, Pay.parse("solana:$T?amount=1")!!.lamports); assertEquals(500_000_000L, Pay.parse("solana:$T?amount=.5")!!.lamports)
        assertEquals(1_000_000_000L, Pay.parse("solana:$T?amount=1.")!!.lamports); assertEquals(9_000_000_000_000_000_000L, Pay.parse("solana:$T?amount=9000000000")!!.lamports)
        // A huge coin amount is read (the coin's decimals are not known yet) and then refused by the units check.
        assertNull(Tokens.units(Pay.parse("solana:$T?amount=99999999999999999999&spl-token=$USDC")!!.amount!!, 6))
    }

    @Test fun refusesAnAmountThatDoesNotFitTheCoin() {
        val ok = Tokens.judge(DEV, false, null)
        assertTrue(Tokens.fit(ok, BigDecimal("4.2")).ok); assertTrue(Tokens.fit(ok, null).ok)
        Tokens.fit(ok, BigDecimal("0.0000001")).let { assertFalse(it.ok); assertTrue(it.say.contains("only 6 decimals")) }
    }

    @Test fun checksTheCoinOnTheNetworkBeingPaid() {
        val mint = ByteArray(82).also { it[44] = 6; it[45] = 1 }
        assertNull(Tokens.mintRefusal(Tokens.TOKEN, mint, 6))
        // The coin on Solana says 9 decimals but the check said 6: the amount can't be trusted.
        assertTrue(Tokens.mintRefusal(Tokens.TOKEN, mint.copyOf().also { it[44] = 9 }, 6)!!.contains("has 9 decimals, but the check said 6"))
        assertTrue(Tokens.mintRefusal(Tokens.TOKEN_2022, mint, 6)!!.contains("Token-2022"))
        assertTrue(Tokens.mintRefusal(null, null, 6)!!.contains("doesn't exist"))
        assertTrue(Tokens.mintRefusal(Tokens.TOKEN, mint.copyOf().also { it[45] = 0 }, 6)!!.contains("isn't a coin"))
        assertTrue(Tokens.mintRefusal("11111111111111111111111111111111", ByteArray(0), 6)!!.contains("isn't a coin"))
    }

    @Test fun readsTokenAccounts() {
        val d = ByteArray(165); Base58.decode(DEV).copyInto(d, 0); Base58.decode(F).copyInto(d, 32)
        for (i in 0 until 8) d[64 + i] = (4_200_000L ushr (8 * i)).toByte(); d[108] = 1
        assertEquals(TokenAccount(DEV, F, 4_200_000, false), Tokens.account(Tokens.TOKEN, d))
        assertTrue(Tokens.account(Tokens.TOKEN, d.copyOf().also { it[108] = 2 })!!.frozen)
        assertNull(Tokens.account(Tokens.TOKEN, d.copyOf().also { it[108] = 0 })) // not opened
        assertNull(Tokens.account(Tokens.TOKEN_2022, d)); assertNull(Tokens.account(Tokens.TOKEN, ByteArray(82)))
    }

    companion object {
        const val F = "7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV"; const val T = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
        const val USDC = Tokens.USDC; const val DEV = Tokens.DEVNET_USDC
        const val COPY = "USDC2yom19PGXYCNYSbj7K5je9shQLQ7wfDkcdXyqeB" // "USDC-SOL", a real token CoinGecko does not tie to USD Coin
        const val CLAIM = "Htgg8GCZV3xh8UfYxAgcDQs6kWogX34xdFjB6kY4ruNV"; const val BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        const val NONE = "5EnybWxyNQAPa7tMHWhRwWu6SXfJGwkSdPj4QRoytN4f"; const val NODEC = "792DTZe3BZL3aYHUrbNwfZtu2gF6BDwB7H8q7pJzxwhW"
        const val DOWN = "3Jpj5SGuRsTwTHPpisscua8m6XiN9MrjLzSUwj4e6qWA"
        const val R1 = PricesTest.R1; const val R2 = PricesTest.R2
        const val HASH = "EkSnNWid2cvwEVnVx9aBqawnmiCNiDgp3gUdkDPTKN1N"
        const val TX_PLAIN = "FB7FmtvLSKcGuyHmZv2XEMA9ciZFLbHhtHjP7SRMD4sr1EpJnGo48gWBchCWFYqjU8DGavrQhqp8F1DunfhzMrW8N1oLDk48Poibemj97YKCCvjz4Txf567rLuCy7mqEgKaAJ57Si2Fu41KQTbRJnbwnDQukJUsNERJzuNJuLF62QDSR14ocnZM2YvWDAUMCSZAN7hfeMKjH7F7UKKCwG7U8WFYDb5bdxRs1hdGepmKRADa6q5cQddAiTwBSXd8J51dVr5E9wPj2JBnFjN4iQWYxc9g9vs4ATrse5FP5h5eSmF4XzShw9MCrhmuajMU2dajMFF6Xf8sgf7bkHUanEZ6ss7eki4T4S7TrEVgmjFp55RqA92kgytmHCH8y"
        const val TX_SHOP = "8vXkGmVeH53U7wA5ESgCkk4Tn88fNm2nUU3Gd6sqDWUqa8Pr7WbpXcMNSTJ499FMrTizaht79z39Yzb8JvVAroPVR7y5srogZqY3VsRqtbVeoG6TtWxqu3Wc9DbMbxDMSSAX38EBtQYwHXzArYfzMcTkNgVrzpcJHpygJ5NEbmdfQRGUPQGunh6KZUWh7p47VTKZ96Eg3WJFDKL17ZEqqdRmkfajkZpMoQNfTskHkw55njEA2nc7DAVnnJu7bJpM9zrpwBUbGtiCLkcdm4TbaxDW425HUAQPX2cPHVbULZmnNcG1fwjEnTXUJRBmHGxxKJ4fHNHHDwicKbChVRwodUNvpu6MsfuV1LXYCfUdhaDH2wBZkiYFhriH9EWgkZH1SmqRkv9WBHavFGwVMceyLpX4UcPetuY9foAjgW8Px4S1n8t3xwyRvVqZfdE2cK3turDgCGFLhF26jyWVWLviiqYqxqUgiykMk79JVngxmBqZPdViydjBVTomYiLwCLXuVDWUohkWghKvYiooj"
        const val TX_2022 = "FB7FmtvLSKcGuyHmZv2XEMA9ciZFLbHhtHjP7SRMD4sr1EpJnGo48gWBchCWFYqjU8DGavrQhqp8F1DunfhzMrW8N1oLDk48Poibemj97YKCCvjz4Txf567rLuCy7mqEgKaAJ57SiGudq6dGdAZPTZguaSqTEFwU64xFhq2ZdVexFjQtnVUC393yXYX7gbR4frtrZKAaFoWq2BqZjW3ZW5eFJ2kJkwMR7bjSzjFz6bmPGjXd1BZAGEZdXeErKmfxyTdEmw2bd1fe6A5Bxg6Na8qE3Cs6r2Qr5oB2qacQaviSg3d52S7spV4tCDJukcmvwyqXPot6nMVjkgCwbhVjW5N6h5vQXmJhzZusKoTqGYHuM3M37skFUTNvCvsP"
    }

    @Test fun theButtonKnowsWhetherTheWalletCoversASolPayment() {
        val q = Quote(units = 113_000_000, money = 6.5, currency = "usd", usd = 6.5, until = 0, fromCamera = false)
        org.junit.Assert.assertEquals(false, covers(29_000_000, q))                    // 0.029 SOL for a 0.113 SOL payment
        org.junit.Assert.assertEquals(true, covers(113_005_000, q))                    // exactly the payment and its fee
        org.junit.Assert.assertEquals(false, covers(113_004_999, q))                   // one lamport short of the fee
        org.junit.Assert.assertNull(covers(null, q)); org.junit.Assert.assertNull(covers(29_000_000, null))   // not known yet: say nothing
        org.junit.Assert.assertNull(covers(0, q.copy(coin = "USDC", decimals = 6)))    // a coin: the wallet checks it
    }
}
