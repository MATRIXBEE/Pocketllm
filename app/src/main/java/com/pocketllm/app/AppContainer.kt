package com.pocketllm.app

import android.content.Context
import com.pocketllm.app.benchmarks.BenchmarkRunner
import com.pocketllm.app.chat.ChatController
import com.pocketllm.app.data.db.PocketDatabase
import com.pocketllm.app.data.settings.SettingsRepository
import com.pocketllm.app.downloads.DownloadManager
import com.pocketllm.app.inference.InferenceEngine
import com.pocketllm.app.models.ModelImporter
import com.pocketllm.app.models.ModelLoader
import com.pocketllm.app.models.ModelRepository
import com.pocketllm.app.system.DeviceMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: one instance per process, created by [PocketLLMApp]. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: PocketDatabase = PocketDatabase.create(context)
    val settings = SettingsRepository(context)
    val device = DeviceMonitor(context)
    val engine = InferenceEngine()
    val models = ModelRepository(context, database.models())
    val downloads = DownloadManager(context, database.downloads(), models)
    val chat = ChatController(appScope, database, engine, settings, models, device)
    val loader = ModelLoader(appScope, engine, chat, settings, models, device)
    val importer = ModelImporter(context, models, engine, device)
    val benchmarks = BenchmarkRunner(appScope, engine, device, database.benchmarks())
}
