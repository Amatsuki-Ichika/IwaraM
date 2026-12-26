package io.github.amatsukiichika.iwaram.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTextTest {

    @Test
    fun dropsDownloadButtonRowAndKeepsNotes() {
        val body = """
            [![Android arm64 | Download](https://img.shields.io/badge/a?style=for-the-badge)](https://example.com/a.apk) [![Checksum | .sha256](https://img.shields.io/badge/b?style=for-the-badge)](https://example.com/a.apk.sha256)

            ### Added

            - Local library: Videos / Authors / Tags tabs.
        """.trimIndent()
        assertEquals(
            "Added\n\n- Local library: Videos / Authors / Tags tabs.",
            formatReleaseNotes(body)
        )
    }

    @Test
    fun stripsMarkdownSyntax() {
        val body = "### Fixed\n\n- The **sort** menu now uses `Published` and [CHANGELOG.md](https://example.com).\n\n> This is a pre-release build."
        assertEquals(
            "Fixed\n\n- The sort menu now uses Published and CHANGELOG.md.\n\nThis is a pre-release build.",
            formatReleaseNotes(body)
        )
    }

    @Test
    fun returnsNullWhenBodyHasOnlyButtons() {
        val body = "[![Download](https://img.shields.io/x)](https://example.com/a.apk)"
        assertNull(formatReleaseNotes(body))
    }

    @Test
    fun returnsNullForBlankBody() {
        assertNull(formatReleaseNotes("   \n\n"))
    }

    @Test
    fun truncatesLongBodyToLimitWithEllipsis() {
        val result = formatReleaseNotes("x".repeat(RELEASE_NOTES_LIMIT + 50))!!
        assertEquals(RELEASE_NOTES_LIMIT + 1, result.length)
        assertTrue(result.endsWith("…"))
    }

    @Test
    fun keepsPlainTextAndNormalizesBlankLines() {
        val body = "\n\nFirst line\n\n\n\nSecond line\n\n"
        assertEquals("First line\n\nSecond line", formatReleaseNotes(body))
    }

    @Test
    fun keepsLinkOnlyBullet() {
        val body = "- [Release discussion](https://example.com/thread)"
        assertEquals("- Release discussion", formatReleaseNotes(body))
    }

    @Test
    fun keepsTextLinesThatContainBothTextAndLinks() {
        val body = "**Full changelog**: [CHANGELOG.md](https://example.com/CHANGELOG.md) · [compare](https://example.com/c)"
        assertEquals("Full changelog: CHANGELOG.md · compare", formatReleaseNotes(body))
    }
}
