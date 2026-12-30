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

    var activeFtpServerId: String
        get() = prefs.getString("active_ftp_server_id", DhakaFlixCatalog.DEFAULT_FTP_SERVER_ID)
            ?.takeIf { it.isNotBlank() } ?: DhakaFlixCatalog.DEFAULT_FTP_SERVER_ID
        set(value) = prefs.edit().putString("active_ftp_server_id", value.trim()).apply()

    fun getCachedCategoriesJson(serverId: String): String =
        prefs.getString("ftp_categories_$serverId", "") ?: ""

    fun setCachedCategoriesJson(serverId: String, json: String) {
        prefs.edit().putString("ftp_categories_$serverId", json).apply()
    }
}
