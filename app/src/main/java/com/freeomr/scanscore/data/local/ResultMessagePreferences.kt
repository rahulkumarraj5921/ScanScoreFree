package com.freeomr.scanscore.data.local

import android.content.Context
import com.freeomr.scanscore.domain.model.MessageChannel
import com.freeomr.scanscore.domain.model.ResultMessageTemplate

/**
 * Private SharedPreferences persistence for per-coaching result message templates,
 * preferred send channel (SMS / WhatsApp), country code, and per-exam sent scan IDs.
 * Automatically excluded from Google Drive auto-backup via backup_rules.xml.
 */
class ResultMessagePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readTemplate(workspaceId: Long): String {
        val saved = prefs.getString(keyTemplate(workspaceId), null)
        return if (saved.isNullOrBlank()) ResultMessageTemplate.DEFAULT_TEMPLATE else saved
    }

    fun saveTemplate(workspaceId: Long, template: String) {
        val clean = template.trim()
        if (clean.isEmpty() || clean == ResultMessageTemplate.DEFAULT_TEMPLATE) {
            prefs.edit().remove(keyTemplate(workspaceId)).apply()
        } else {
            prefs.edit().putString(keyTemplate(workspaceId), clean).apply()
        }
    }

    fun readDefaultChannel(): MessageChannel =
        MessageChannel.fromStorageKey(prefs.getString(KEY_DEFAULT_CHANNEL, null))

    fun saveDefaultChannel(channel: MessageChannel) {
        prefs.edit().putString(KEY_DEFAULT_CHANNEL, channel.storageKey).apply()
    }

    fun readCountryCode(): String =
        ResultMessageTemplate.sanitizeCountryCode(prefs.getString(KEY_COUNTRY_CODE, "91") ?: "91")

    fun saveCountryCode(countryCode: String) {
        prefs.edit().putString(KEY_COUNTRY_CODE, ResultMessageTemplate.sanitizeCountryCode(countryCode)).apply()
    }

    fun readSentScanIds(examId: Long): Set<Long> {
        val raw = prefs.getStringSet(keySentIds(examId), emptySet()).orEmpty()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun markScanSent(examId: Long, scanId: Long): Set<Long> {
        val next = readSentScanIds(examId).toMutableSet().apply { add(scanId) }
        prefs.edit().putStringSet(keySentIds(examId), next.map { it.toString() }.toSet()).apply()
        return next
    }

    fun unmarkScanSent(examId: Long, scanId: Long): Set<Long> {
        val next = readSentScanIds(examId).toMutableSet().apply { remove(scanId) }
        if (next.isEmpty()) {
            prefs.edit().remove(keySentIds(examId)).apply()
        } else {
            prefs.edit().putStringSet(keySentIds(examId), next.map { it.toString() }.toSet()).apply()
        }
        return next
    }

    fun clearExamSentIds(examId: Long) {
        prefs.edit().remove(keySentIds(examId)).apply()
    }

    private fun keyTemplate(workspaceId: Long) = "template_ws_$workspaceId"
    private fun keySentIds(examId: Long) = "sent_exam_$examId"

    companion object {
        private const val PREFS_NAME = "scanscore_result_message_prefs"
        private const val KEY_DEFAULT_CHANNEL = "default_channel"
        private const val KEY_COUNTRY_CODE = "default_country_code"
    }
}
