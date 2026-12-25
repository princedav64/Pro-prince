package com.proprince.proxy

import android.content.Context

data class ProxyConfig(
    val httpEnabled: Boolean,
    val httpPort: Int,
    val socksEnabled: Boolean,
    val socksPort: Int,
    val authEnabled: Boolean,
    val username: String,
    val password: String
)

object ProxyPrefs {
    private const val PREFS_NAME = "pro_prince_prefs"
    private const val KEY_HTTP_ENABLED = "http_enabled"
    private const val KEY_HTTP_PORT = "http_port"
    private const val KEY_SOCKS_ENABLED = "socks_enabled"
    private const val KEY_SOCKS_PORT = "socks_port"
    private const val KEY_AUTH_ENABLED = "auth_enabled"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD = "password"

    fun load(context: Context): ProxyConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ProxyConfig(
            httpEnabled = prefs.getBoolean(KEY_HTTP_ENABLED, true),
            httpPort = prefs.getInt(KEY_HTTP_PORT, 8080),
            socksEnabled = prefs.getBoolean(KEY_SOCKS_ENABLED, false),
            socksPort = prefs.getInt(KEY_SOCKS_PORT, 1080),
            authEnabled = prefs.getBoolean(KEY_AUTH_ENABLED, false),
            username = prefs.getString(KEY_USERNAME, "") ?: "",
            password = prefs.getString(KEY_PASSWORD, "") ?: ""
        )
    }

    fun save(context: Context, config: ProxyConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HTTP_ENABLED, config.httpEnabled)
            .putInt(KEY_HTTP_PORT, config.httpPort)
            .putBoolean(KEY_SOCKS_ENABLED, config.socksEnabled)
            .putInt(KEY_SOCKS_PORT, config.socksPort)
            .putBoolean(KEY_AUTH_ENABLED, config.authEnabled)
            .putString(KEY_USERNAME, config.username)
            .putString(KEY_PASSWORD, config.password)
            .apply()
    }
}
