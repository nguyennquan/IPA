package com.nguyennquan.rr2autofarmer.assets

import java.nio.ByteBuffer

/**
 * Ô của một ký tự trên trang font (distance field, mức 127 là đường viền), tính bằng pixel của trang.
 *
 * [offsetX] là độ lệch của ô so với bút, [ascent] là khoảng từ đường chân chữ lên mép trên ô, [advance] là bước nhảy của bút.
 */
data class GlyphCell(
    val left: Int, val top: Int, val right: Int, val bottom: Int, val page: Int,
    val offsetX: Float = 0f, val ascent: Float = 0f, val advance: Int = 0,
)

/** Bảng ký tự của file `.font` trong game. */
class GameFont private constructor(private val data: ByteBuffer, private val charMap: Int, private val blocks: Int, private val glyphs: Int) {

    fun glyph(char: Char): GlyphCell? {
        val block = u16(blocks + 2 * (char.code shr 8)) ?: return null
        if (block == NONE) return null
        val index = u16(charMap + 2 * (block * BLOCK + (char.code and 0xFF))) ?: return null
        if (index == NONE) return null
        val at = glyphs + index * GLYPH_BYTES
        if (at + GLYPH_BYTES > data.capacity()) return null
        val cell = GlyphCell(
            u16(at + 4)!!, u16(at + 8)!!, u16(at + 6)!!, u16(at + 10)!!, data.get(at + 14).toInt() and 0xFF,
            data.getShort(at) / METRIC, data.getShort(at + 2) / METRIC, data.get(at + 15).toInt() and 0xFF,
        )
        return cell.takeIf { it.right > it.left && it.bottom > it.top }
    }

    private fun u16(at: Int): Int? = if (at < 0 || at + 2 > data.capacity()) null else data.getShort(at).toInt() and 0xFFFF

    companion object {
        private const val NONE = 0xFFFF
        private const val BLOCK = 256
        private const val GLYPH_BYTES = 18

        /** Độ lệch và chiều cao lưu theo phần tư pixel. */
        private const val METRIC = 4f

        // Vị trí con trỏ trong phần đầu của font; giá trị thật nằm ở bảng liên kết (chunk áp chót hoặc chunk có dạng 16 byte một dòng).
        private const val CHAR_MAP_POINTER = 0x08
        private const val BLOCK_POINTER = 0x18
        private const val GLYPH_POINTER = 0x68

        fun parse(bytes: ByteArray): GameFont? {
            val file = KrofFile.parse(bytes) ?: return null
            for (index in 1 until file.count) {
                val links = links(file.buffer(index)) ?: continue
                val font = GameFont(file.buffer(0), links[CHAR_MAP_POINTER] ?: continue, links[BLOCK_POINTER] ?: continue, links[GLYPH_POINTER] ?: continue)
                if (('0'..'9').all { font.glyph(it) != null }) return font
            }
            return null
        }

        private fun links(table: ByteBuffer): Map<Int, Int>? {
            if (table.capacity() == 0 || table.capacity() % 16 != 0) return null
            return (0 until table.capacity() step 16).filter { table.getInt(it) == 0 }.associate { table.getInt(it + 4) to table.getInt(it + 8) }
        }
    }
}
