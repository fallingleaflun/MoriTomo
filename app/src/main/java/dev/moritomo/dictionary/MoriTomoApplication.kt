package dev.moritomo.dictionary

import android.app.Application
import dev.moritomo.dictionary.data.AppContainer

class MoriTomoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

