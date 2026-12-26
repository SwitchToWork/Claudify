package com.switchtowork.claudify.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.switchtowork.claudify.di.AppGraph

/** The app's dependency graph, handed to every screen through composition. */
val LocalAppGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph was not provided") }

/** Builds a ViewModel with the graph in scope, owned by the current navigation entry. */
@Composable
inline fun <reified VM : ViewModel> graphViewModel(key: String? = null, crossinline create: (AppGraph) -> VM): VM {
    val graph = LocalAppGraph.current
    val factory =
        viewModelFactory {
            initializer { create(graph) }
        }
    return if (key == null) viewModel(factory = factory) else viewModel(key = key, factory = factory)
}
