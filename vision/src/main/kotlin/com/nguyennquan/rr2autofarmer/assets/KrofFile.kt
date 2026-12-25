package com.nguyennquan.rr2autofarmer.assets

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Bộ đọc container "KROF" của game, chỉ đọc.
 *
 * Asset luôn được đọc trực tiếp từ bản game người dùng đã cài trên máy; app không kèm và không sao chép asset nào.
 */
internal class KrofFile private constructor(private val data: ByteArray, private val chunks: List<Chunk>) {
    class Chunk(val offset: Int, val size: Int, val type: Int, val flags: Int)

    val count: Int get() = chunks.size

    fun size(index: Int): Int = chunks[index].size

    fun bytes(index: Int): ByteArray = chunks[index].let { data.copyOfRange(it.offset, it.offset + it.size) }

    fun buffer(index: Int): ByteBuffer = ByteBuffer.wrap(bytes(index)).order(ByteOrder.LITTLE_ENDIAN)

    companion object {
        private const val HEADER = 12
        private const val ENTRY = 12

        fun parse(data: ByteArray): KrofFile? {
            if (data.size < HEADER + ENTRY || String(data, 0, 4, Charsets.ISO_8859_1) != "KROF") return null
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val count = buffer.getShort(6).toInt() and 0xFFFF
            if (count == 0 || HEADER + count * ENTRY > data.size) return null
            val chunks = List(count) { i ->
                val at = HEADER + i * ENTRY
                Chunk(buffer.getInt(at), buffer.getInt(at + 4), buffer.getShort(at + 8).toInt() and 0xFFFF, buffer.getShort(at + 10).toInt() and 0xFFFF)
            }
            val valid = chunks.all { it.offset >= 0 && it.size >= 0 && it.offset.toLong() + it.size <= data.size }
            return if (valid) KrofFile(data, chunks) else null
        }
    }
}
