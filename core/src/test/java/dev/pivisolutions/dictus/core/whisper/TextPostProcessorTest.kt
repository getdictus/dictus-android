package dev.pivisolutions.dictus.core.whisper

import org.junit.Assert.assertEquals
import org.junit.Test

class TextPostProcessorTest {

    @Test
    fun `empty input returns empty string`() {
        assertEquals("", TextPostProcessor.process(""))
    }

    @Test
    fun `whitespace-only input returns empty string`() {
        assertEquals("", TextPostProcessor.process("   "))
    }

    @Test
    fun `trims whitespace and appends period-space when no trailing punctuation`() {
        assertEquals("hello world. ", TextPostProcessor.process("  hello world  "))
    }

    @Test
    fun `text without punctuation gets period-space appended`() {
        assertEquals("Bonjour. ", TextPostProcessor.process("Bonjour"))
    }

    @Test
    fun `text ending with period gets space appended`() {
        assertEquals("Bonjour. ", TextPostProcessor.process("Bonjour."))
    }

    @Test
    fun `text ending with question mark gets space appended`() {
        assertEquals("Vraiment? ", TextPostProcessor.process("Vraiment?"))
    }

    @Test
    fun `text ending with exclamation gets space appended`() {
        assertEquals("Super! ", TextPostProcessor.process("Super!"))
    }

    @Test
    fun `text ending with ellipsis gets space appended`() {
        assertEquals("Etc... ", TextPostProcessor.process("Etc..."))
        assertEquals("Etc… ", TextPostProcessor.process("Etc…"))
    }

    @Test
    fun `text ending with comma, semicolon, or colon gets space instead of period`() {
        assertEquals("Bonjour, ", TextPostProcessor.process("Bonjour,"))
        assertEquals("Oui ; ", TextPostProcessor.process("Oui ;"))
        assertEquals("Attention : ", TextPostProcessor.process("Attention :"))
    }

    @Test
    fun `trailing newline is preserved without appending period or space`() {
        assertEquals("fin\n", TextPostProcessor.process("fin\n"))
        assertEquals("fin.\n", TextPostProcessor.process("fin.\n"))
        assertEquals("fin\n\n", TextPostProcessor.process("fin\n\n"))
        assertEquals("fin\n", TextPostProcessor.process("  fin\n  "))
        assertEquals("fin\n", TextPostProcessor.process("fin  \n"))
    }

    @Test
    fun `newline-only input returns empty string`() {
        assertEquals("", TextPostProcessor.process("\n"))
        assertEquals("", TextPostProcessor.process("\n\n"))
    }

    @Test
    fun `multiline text keeps internal line breaks and finishes the last line`() {
        assertEquals("Ligne 1\nLigne 2. ", TextPostProcessor.process("Ligne 1  \nLigne 2"))
        assertEquals("Ligne 1.\nÇa va ? ", TextPostProcessor.process("Ligne 1.\nÇa va ?"))
    }

    @Test
    fun `sentence punctuation inside closing quotes or parens does not get a second period`() {
        assertEquals("She said \"done.\" ", TextPostProcessor.process("She said \"done.\""))
        assertEquals("Il a dit « c'est fini. » ", TextPostProcessor.process("Il a dit « c'est fini. »"))
        assertEquals("(hello.) ", TextPostProcessor.process("(hello.)"))
        assertEquals("She said \"done\". ", TextPostProcessor.process("She said \"done\""))
    }
}
