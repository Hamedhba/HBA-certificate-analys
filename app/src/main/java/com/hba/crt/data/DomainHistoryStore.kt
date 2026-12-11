package com.hba.crt.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class DomainHistoryEntry(
    val domain: String,
    val lastAnalyzedAtMillis: Long
)

interface DomainHistoryRepository {
    fun loadHistory(): List<DomainHistoryEntry>
    fun recordDomain(domain: String, timestampMillis: Long = System.currentTimeMillis()): List<DomainHistoryEntry>
    fun clearHistory(): List<DomainHistoryEntry>
}

/**
 * Local offline-capable store for the last 10 unique analyzed domains using SharedPreferences.
 */
class SharedPrefsDomainHistoryStore(
    private val prefs: SharedPreferences
) : DomainHistoryRepository {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    companion object {
        private const val PREFS_NAME = "crt_hba_domain_history"
        private const val KEY_ENTRIES = "recent_domains_json"
        const val MAX_HISTORY_SIZE = 10
    }

    override fun loadHistory(): List<DomainHistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return parseJson(raw)
    }

    override fun recordDomain(domain: String, timestampMillis: Long): List<DomainHistoryEntry> {
        val normalized = domain.trim()
        if (normalized.isEmpty()) return loadHistory()

        val existing = loadHistory()
        val deduped = existing.filterNot {
            it.domain.equals(normalized, ignoreCase = true)
        }
        val updated = (listOf(DomainHistoryEntry(normalized, timestampMillis)) + deduped)
            .take(MAX_HISTORY_SIZE)
        saveJson(updated)
        return updated
    }

    override fun clearHistory(): List<DomainHistoryEntry> {
        prefs.edit().remove(KEY_ENTRIES).apply()
        return emptyList()
    }

    private fun parseJson(raw: String): List<DomainHistoryEntry> {
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<DomainHistoryEntry>()
            val seen = HashSet<String>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val domain = obj.optString("domain", "").trim()
                val timestamp = obj.optLong("timestamp", 0L)
                if (domain.isNotEmpty() && seen.add(domain.lowercase(Locale.ROOT))) {
                    list.add(DomainHistoryEntry(domain, timestamp))
                }
                if (list.size >= MAX_HISTORY_SIZE) break
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveJson(entries: List<DomainHistoryEntry>) {
        val array = JSONArray()
        for (entry in entries.take(MAX_HISTORY_SIZE)) {
            val obj = JSONObject()
            obj.put("domain", entry.domain)
            obj.put("timestamp", entry.lastAnalyzedAtMillis)
            array.put(obj)
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }
}
