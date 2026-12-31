package com.theveloper.pixelplay.data.backup.module

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * library 模块导出时的封面预算：同一张封面只读一次；累计超出上限后不再内嵌。
 * 背景：以前每首歌都内嵌一份封面 Base64，几千首歌的曲库会撑出几百 MB，导出慢且导入必超 64MB 上限。
 */
class ArtworkBudgetTest {

    @Test
    fun `the same artwork uri is read once and reused`() {
        var reads = 0
        val budget = ArtworkBudget(maxTotalChars = 1_000) { uri ->
            reads++
            "base64-of-$uri"
        }

        assertEquals("base64-of-a", budget.embed("a"))
        assertEquals("base64-of-a", budget.embed("a"))
        assertEquals("base64-of-a", budget.embed("a"))
        assertEquals(1, reads)
    }

    @Test
    fun `embedding stops once the budget is spent`() {
        val budget = ArtworkBudget(maxTotalChars = 5) { "xxxxx".take(3) }

        assertEquals("xxx", budget.embed("first"))   // 3 / 5
        assertNull(budget.embed("second"))           // 再放 3 个字符会超
        assertNull(budget.embed("third"))
        // 已经内嵌过的仍然可用
        assertEquals("xxx", budget.embed("first"))
    }

    @Test
    fun `an unreadable artwork is not retried`() {
        var reads = 0
        val budget = ArtworkBudget(maxTotalChars = 1_000) {
            reads++
            null
        }

        assertNull(budget.embed("a"))
        assertNull(budget.embed("a"))
        assertEquals(1, reads)
    }

    @Test
    fun `blank uris are ignored`() {
        var reads = 0
        val budget = ArtworkBudget(maxTotalChars = 1_000) {
            reads++
            "x"
        }

        assertNull(budget.embed(null))
        assertNull(budget.embed(""))
        assertNull(budget.embed("   "))
        assertEquals(0, reads)
    }
}
