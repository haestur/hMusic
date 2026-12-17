package com.haudio.core.audioengine

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class AudioEngineStreamMetadataTest {

    @Test
    fun `reads open FFmpeg stream metadata including M4A ALAC bit depth`() {
        val nativeEngine: NativeAudioEngine = mockk(relaxed = true)
        every { nativeEngine.create() } returns 1234L
        every { nativeEngine.nativeGetStreamMetadata(1234L) } returns "alac|48000|24|2|804|210000"

        val controller = AudioEngineController(nativeEngine)
        controller.getOrCreateHandle()

        val metadata = controller.getOpenStreamMetadata()
        assertNotNull(metadata)
        assertEquals("alac", metadata?.codecName)
        assertEquals(48_000, metadata?.sampleRateHz)
        assertEquals(24, metadata?.bitDepth)
        assertEquals(2, metadata?.channels)
        assertEquals(804, metadata?.bitrateKbps)
        assertEquals(210_000L, metadata?.durationMs)
    }
}
