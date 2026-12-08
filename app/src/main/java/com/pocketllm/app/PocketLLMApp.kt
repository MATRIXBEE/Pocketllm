package com.pocketllm.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.pocketllm.app.data.db.DownloadStatus
import com.pocketllm.app.downloads.DownloadWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PocketLLMApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        DownloadWorker.createChannel(this)

        container.appScope.launch {
            val recovered = container.database.messages().recoverInterrupted()
            if (recovered > 0) Log.i(TAG, "Marked $recovered interrupted replies as stopped")
            container.models.pruneMissing()
            // Downloads that were running when the process died show as paused (resumable).
            container.database.downloads().observeAll().first()
                .filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.VERIFYING }
                .forEach {
                    container.database.downloads().setStatus(it.catalogId, DownloadStatus.PAUSED, null, System.currentTimeMillis())
                }
            container.loader.autoLoad()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The system is about to kill background processes. Free the model (hundreds of MB to
        // several GB) rather than being killed; nothing is lost because chats are in Room.
        @Suppress("DEPRECATION")
        val critical = level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        if (critical && container.engine.loadedInfo != null && !container.chat.isBusy) {
            Log.w(TAG, "onTrimMemory($level): unloading model to free memory")
            container.loader.unload()
        }
    }

    companion object {
        private const val TAG = "PocketLLMApp"
    }
}
