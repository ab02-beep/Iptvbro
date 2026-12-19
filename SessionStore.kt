package com.example.iptvapp.data

import android.content.Context

data class XtreamCredentials(val host: String, val username: String, val password: String)

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("xtream_prefs", Context.MODE_PRIVATE)

    fun save(creds: XtreamCredentials) {
        prefs.edit()
            .putString("host", creds.host)
            .putString("user", creds.username)
            .putString("pass", creds.password)
            .apply()
    }

    fun load(): XtreamCredentials? {
        val h = prefs.getString("host", null) ?: return null
        val u = prefs.getString("user", null) ?: return null
        val p = prefs.getString("pass", null) ?: return null
        return XtreamCredentials(h, u, p)
    }

    fun clear() = prefs.edit().clear().apply()
}
