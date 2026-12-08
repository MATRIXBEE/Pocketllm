package com.pocketllm.app

import com.pocketllm.app.models.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    @Test fun idsAndFilesAreUnique() {
        val m = ModelCatalog.models
        assertEquals(m.size, m.map { it.id }.toSet().size)
        assertEquals(m.size, m.map { it.repo + "/" + it.fileName }.toSet().size)
    }

    @Test fun exactlyOneRecommendedAndItIsQwen3_1_7B_Q4KM() {
        assertEquals(1, ModelCatalog.models.count { it.recommended })
        assertEquals("Qwen3-1.7B-Q4_K_M.gguf", ModelCatalog.recommended.fileName)
    }

    @Test fun requiredFamiliesPresent() {
        val files = ModelCatalog.models.map { it.fileName }
        assertTrue("Qwen3-1.7B-Q4_K_M.gguf" in files)
        assertTrue("Qwen3-4B-Q4_K_M.gguf" in files)
        assertTrue("gemma-3-1b-it-Q4_K_M.gguf" in files)
    }

    @Test fun urlsUseHuggingFaceResolveEndpoint() {
        for (m in ModelCatalog.models) {
            assertEquals("https://huggingface.co/${m.repo}/resolve/main/${m.fileName}", m.downloadUrl)
            assertTrue(m.fileName.endsWith(".gguf"))
            assertTrue(m.fileName.contains(m.quantization))
            assertTrue(m.sizeBytes > 100_000_000)
        }
    }

    @Test fun largeModelCarriesMemoryWarning() {
        assertNotNull(ModelCatalog.byId("qwen3-4b-q4_k_m")!!.warning)
    }
}
