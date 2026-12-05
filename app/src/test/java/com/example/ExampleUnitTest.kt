package com.example

import com.example.audio.CarVoiceEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun wavEncoder_writesValidRiffHeader() {
        val pcm = ByteArray(320) { 1 }
        val wav = CarVoiceEngine.encodePcm16ToWav(pcm, sampleRate = 16000, channels = 1)
        assertEquals(44 + 320, wav.size)
        assertEquals('R'.code.toByte(), wav[0])
        assertEquals('I'.code.toByte(), wav[1])
        assertEquals('F'.code.toByte(), wav[2])
        assertEquals('F'.code.toByte(), wav[3])
        assertEquals('W'.code.toByte(), wav[8])
        assertEquals('A'.code.toByte(), wav[9])
        assertEquals('V'.code.toByte(), wav[10])
        assertEquals('E'.code.toByte(), wav[11])
    }
}
