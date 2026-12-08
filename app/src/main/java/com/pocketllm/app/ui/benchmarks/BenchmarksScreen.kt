package com.pocketllm.app.ui.benchmarks

import androidx.compose.runtime.Composable
import com.pocketllm.app.ui.components.EmptyState
import com.pocketllm.app.ui.components.PocketScaffold

@Composable
fun BenchmarksScreen() {
    PocketScaffold(title = "Benchmarks") {
        EmptyState(
            title = "No measurements yet",
            body = "Load time, prompt processing, tokens per second and peak memory are measured from real inference runs in Milestone 5. Numbers are never fabricated."
        )
    }
}
