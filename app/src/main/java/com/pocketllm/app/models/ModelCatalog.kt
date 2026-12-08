package com.pocketllm.app.models

/**
 * Curated, verified download catalog.
 *
 * Every repository and file name below was checked against the public Hugging Face API
 * (huggingface.co/api/models/<repo> and /tree/main) in December 2026: each repository is
 * public, not gated, and the file sizes are the exact byte counts reported there.
 *
 * Integrity: the downloader does not trust a hard-coded hash. It reads the SHA-256 that
 * Hugging Face publishes for each LFS file (X-Linked-Etag on the resolve endpoint) at
 * download time and verifies the finished file against it, plus the exact size.
 */
data class CatalogModel(
    val id: String,
    val displayName: String,
    val family: String,
    val creator: String,
    val quantizedBy: String,
    val parameterLabel: String,
    val quantization: String,
    val repo: String,
    val fileName: String,
    val sizeBytes: Long,
    val license: String,
    val licenseUrl: String,
    val architecture: String,
    val recommended: Boolean = false,
    val suggestedContext: Int = 2048,
    val summary: String,
    val warning: String? = null,
    val revision: String = "main",
) {
    val downloadUrl: String get() = "https://huggingface.co/$repo/resolve/$revision/$fileName"
    val repoUrl: String get() = "https://huggingface.co/$repo"
}

object ModelCatalog {

    val models: List<CatalogModel> = listOf(
        CatalogModel(
            id = "qwen3-1.7b-q4_k_m",
            displayName = "Qwen3 1.7B",
            family = "Qwen3",
            creator = "Qwen team, Alibaba Cloud",
            quantizedBy = "Unsloth",
            parameterLabel = "1.7B",
            quantization = "Q4_K_M",
            repo = "unsloth/Qwen3-1.7B-GGUF",
            fileName = "Qwen3-1.7B-Q4_K_M.gguf",
            sizeBytes = 1_107_409_472L,
            license = "Apache 2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            architecture = "qwen3",
            recommended = true,
            summary = "Best starting point for an 8 GB phone. Fast, multilingual, " +
                "supports an optional reasoning (thinking) mode.",
        ),
        CatalogModel(
            id = "gemma-3-1b-it-q4_k_m",
            displayName = "Gemma 3 1B Instruct",
            family = "Gemma 3",
            creator = "Google DeepMind",
            quantizedBy = "Unsloth",
            parameterLabel = "1B",
            quantization = "Q4_K_M",
            repo = "unsloth/gemma-3-1b-it-GGUF",
            fileName = "gemma-3-1b-it-Q4_K_M.gguf",
            sizeBytes = 806_058_272L,
            license = "Gemma Terms of Use",
            licenseUrl = "https://ai.google.dev/gemma/terms",
            architecture = "gemma3",
            summary = "Smallest option. Lowest memory use and quickest replies; " +
                "less capable on complex questions.",
        ),
        CatalogModel(
            id = "qwen3-1.7b-q8_0",
            displayName = "Qwen3 1.7B (high quality)",
            family = "Qwen3",
            creator = "Qwen team, Alibaba Cloud",
            quantizedBy = "Unsloth",
            parameterLabel = "1.7B",
            quantization = "Q8_0",
            repo = "unsloth/Qwen3-1.7B-GGUF",
            fileName = "Qwen3-1.7B-Q8_0.gguf",
            sizeBytes = 1_834_426_944L,
            license = "Apache 2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            architecture = "qwen3",
            summary = "Same model with 8-bit weights: slightly better answers, " +
                "about 1.7x the size and slower generation.",
        ),
        CatalogModel(
            id = "qwen3-4b-q4_k_m",
            displayName = "Qwen3 4B",
            family = "Qwen3",
            creator = "Qwen team, Alibaba Cloud",
            quantizedBy = "Unsloth",
            parameterLabel = "4B",
            quantization = "Q4_K_M",
            repo = "unsloth/Qwen3-4B-GGUF",
            fileName = "Qwen3-4B-Q4_K_M.gguf",
            sizeBytes = 2_497_281_312L,
            license = "Apache 2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            architecture = "qwen3",
            summary = "Noticeably smarter, but needs about 3 GB of free RAM and " +
                "generates roughly half as fast as the 1.7B model.",
            warning = "Large model. On an 8 GB phone it may fail to load or be closed by " +
                "Android when other apps are using memory. Keep the context at 2048 tokens.",
        ),
    )

    fun byId(id: String?): CatalogModel? = models.firstOrNull { it.id == id }

    val recommended: CatalogModel get() = models.first { it.recommended }
}
