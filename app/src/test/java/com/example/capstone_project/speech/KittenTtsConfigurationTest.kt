package com.example.capstone_project.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KittenTtsConfigurationTest {
    @Test
    fun `generation callback exposes the typed JNI method and cancellation result`() {
        var shouldContinue = true
        val callback = KittenGenerationCallback { shouldContinue }

        assertEquals(1, callback.invoke(floatArrayOf(0.1f)))
        shouldContinue = false
        assertEquals(0, callback.invoke(floatArrayOf(0.1f)))
        assertEquals(
            Integer::class.java,
            callback.javaClass.getDeclaredMethod("invoke", FloatArray::class.java).returnType,
        )
    }

    @Test
    fun `model settings target the bundled int8 Kitten assets`() {
        val settings = KittenTtsModelSettings()

        assertEquals(
            "tts/kitten-nano-en-v0_8-int8/model.int8.onnx",
            settings.modelAssetPath,
        )
        assertEquals(
            "tts/kitten-nano-en-v0_8-int8/voices.bin",
            settings.voicesAssetPath,
        )
        assertEquals(
            "tts/kitten-nano-en-v0_8-int8/tokens.txt",
            settings.tokensAssetPath,
        )
        assertEquals(2, settings.threadCount)
        assertEquals(1.0f, settings.speed)
        assertEquals(0.2f, settings.silenceScale)
    }

    @Test
    fun `voice catalogue exposes all eight documented speakers`() {
        assertEquals((0..7).toList(), KITTEN_VOICE_OPTIONS.map { option -> option.id })
        assertTrue(KITTEN_VOICE_OPTIONS.all { option -> option.label.isNotBlank() })
    }

    @Test
    fun `cache key changes with every synthesis parameter`() {
        val baseline = KittenTtsCacheKey.create(
            text = "Keep your elbows tucked.",
            speakerId = 1,
        )

        assertNotEquals(
            baseline,
            KittenTtsCacheKey.create("Keep your back neutral.", 1),
        )
        assertNotEquals(
            baseline,
            KittenTtsCacheKey.create("Keep your elbows tucked.", 2),
        )
        assertNotEquals(
            baseline,
            KittenTtsCacheKey.create("Keep your elbows tucked.", 1, speed = 1.1f),
        )
        assertNotEquals(
            baseline,
            KittenTtsCacheKey.create(
                "Keep your elbows tucked.",
                1,
                silenceScale = 0.3f,
            ),
        )
        assertNotEquals(
            baseline,
            KittenTtsCacheKey.create(
                "Keep your elbows tucked.",
                1,
                modelVersion = "next-model-version",
            ),
        )
    }

    @Test
    fun `cache key ignores accidental surrounding whitespace`() {
        assertEquals(
            KittenTtsCacheKey.create("Keep your elbows tucked.", 1),
            KittenTtsCacheKey.create("  Keep your elbows tucked.  ", 1),
        )
    }
}
