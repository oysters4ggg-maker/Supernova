package com.supernova.launcher.mods.gif

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GifDecoderTest {
    @Test
    fun inputAtLimitIsAccepted() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val result = GifDecoder.readLimited(ByteArrayInputStream(bytes), limit = 4) {}
        assertArrayEquals(bytes, result)
    }

    @Test
    fun readsRejectEvenOneByteOverLimit() {
        val input = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5))
        assertThrows(GifDecoder.TooLarge::class.java) {
            GifDecoder.readLimited(input, limit = 4) {}
        }
    }
}
