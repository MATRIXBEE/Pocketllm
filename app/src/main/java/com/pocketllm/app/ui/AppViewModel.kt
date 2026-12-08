package com.pocketllm.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.pocketllm.app.AppContainer
import com.pocketllm.app.PocketLLMApp

/** Creates a ViewModel scoped to the current navigation entry, with access to the app container. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val app = LocalContext.current.applicationContext as PocketLLMApp
    return viewModel(factory = viewModelFactory { initializer { create(app.container) } })
}
