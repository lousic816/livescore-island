package com.livescoreisland.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject

/**
 * Offline name-to-logo index covering 4,600+ club and national-team crests.
 * Logo SVG files remain on the public static CDN and are cached by Coil/HTTP.
 */
internal object TeamLogoCatalog {
    @Volatile private var index: JSONObject? = null
    @Volatile private var baseUrl: String = ""

    private fun load(context: Context) {
        if (index != null) return
        synchronized(this) {
            if (index != null) return
            try {
                val root = context.applicationContext.assets.open("team_logos.json")
                    .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
                baseUrl = root.optString("base").trimEnd('/') + "/"
                index = root.optJSONObject("logos") ?: JSONObject()
            } catch (_: Exception) {
                index = JSONObject()
            }
        }
    }

    private fun normalize(value: String): String =
        java.text.Normalizer.normalize(value.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .filter { it.isLetterOrDigit() }

    fun resolve(context: Context, teamName: String): String {
        if (teamName.isBlank()) return ""
        load(context)
        val catalog = index ?: return ""
        val raw = normalize(teamName)
        val candidates = linkedSetOf(raw)
        var key = raw
        listOf("footballclub", "club", "fc", "cf", "afc", "sc", "ac").forEach { suffix ->
            if (key.endsWith(suffix) && key.length > suffix.length + 2) {
                key = key.removeSuffix(suffix)
                candidates.add(key)
            }
        }
        key = raw
        listOf("fc", "afc", "sc", "ac").forEach { prefix ->
            if (key.startsWith(prefix) && key.length > prefix.length + 2) {
                key = key.removePrefix(prefix)
                candidates.add(key)
            }
        }
        candidates.forEach { candidate ->
            val path = catalog.optString(candidate)
            if (path.isNotBlank()) return baseUrl + Uri.encode(path, "/")
        }
        return ""
    }
}
