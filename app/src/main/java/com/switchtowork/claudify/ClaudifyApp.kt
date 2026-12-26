package com.switchtowork.claudify

import android.app.Application
import com.switchtowork.claudify.di.AppGraph

class ClaudifyApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
