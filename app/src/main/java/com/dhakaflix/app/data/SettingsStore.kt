package com.dhakaflix.app.data

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("dhakaflix_prefs", Context.MODE_PRIVATE)

    var tmdbApiKey: String
        get() = prefs.getString("tmdb_api_key", "") ?: ""
        set(value) = prefs.edit().putString("tmdb_api_key", value.trim()).apply()

    var customServerUrl: String
        get() = prefs.getString("custom_server_url", "") ?: ""
        set(value) = prefs.edit().putString("custom_server_url", value.trim()).apply()
}
