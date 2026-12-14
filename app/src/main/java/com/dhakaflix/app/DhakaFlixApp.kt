package com.dhakaflix.app

import android.app.Application
import com.dhakaflix.app.data.MediaRepository
import com.dhakaflix.app.data.SettingsStore
import com.dhakaflix.app.data.local.AppDatabase
import com.dhakaflix.app.data.network.H5aiClient
import com.dhakaflix.app.data.network.TmdbClient

class DhakaFlixApp : Application() {
    lateinit var repository: MediaRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val h5aiClient = H5aiClient()
        val tmdbClient = TmdbClient(h5aiClient.okHttp)
        val db = AppDatabase.get(this)
        val settings = SettingsStore(this)
        repository = MediaRepository(h5aiClient, tmdbClient, db, settings)
    }
}
