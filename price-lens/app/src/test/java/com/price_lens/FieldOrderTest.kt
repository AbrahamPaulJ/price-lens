package com.price_lens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MainViewModel's init block restores a remembered wallet, which can call back into the class before init has returned.
 * Kotlin gives fields their values top to bottom, so a field declared below init is still null at that moment. Version
 * 2.1.0 crashed on every start with a remembered wallet because one field (dripped) sat below init. This reads the
 * source and fails if any field with a value of its own is declared after init.
 */
class FieldOrderTest {
    private val source = listOf("src/main/java/com/price_lens/MainViewModel.kt", "app/src/main/java/com/price_lens/MainViewModel.kt")
        .map(::File).first { it.exists() }.readLines()

    @Test fun noFieldWithAValueIsDeclaredBelowInit() {
        val start = source.indexOfFirst { it.startsWith("class MainViewModel") }
        val init = source.withIndex().indexOfFirst { (i, l) -> i > start && l.trimEnd() == "    init {" }
        assertTrue("MainViewModel has an init block", start >= 0 && init > start)
        // Class-level declarations are indented by exactly four spaces. A field with a getter (`val x get() = ...`) holds nothing.
        val field = Regex("""^ {4}(?:(?:private|internal|protected|public|lateinit|override) )*(?:val|var) \w+[^(]*=""")
        val late = source.withIndex().filter { (i, l) -> i > init && field.containsMatchIn(l) && !l.contains(" get()") }.map { (i, l) -> "line ${i + 1}: ${l.trim()}" }
        assertEquals("fields declared below init (move them above it)", emptyList<String>(), late)
    }
}
