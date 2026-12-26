package agdesigns.elevatefitness.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceAiModelTest {
    @Test
    fun onlyNano3And4AreSupported() {
        for (name in listOf("nano-v3", "nano-v4-full", "nano-v4-fast", "Nano 3")) {
            assertTrue(name, OnDeviceAiRepository.isSupportedModel(name))
        }
        for (name in listOf("nano-v2", "nano-v1", "nano-v30", "")) {
            assertFalse(name, OnDeviceAiRepository.isSupportedModel(name))
        }
    }
}
