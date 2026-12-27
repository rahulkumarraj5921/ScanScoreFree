package com.freeomr.scanscore.data.local

import android.content.Context
import com.freeomr.scanscore.data.security.FieldEncryptor
import com.freeomr.scanscore.domain.model.MessageChannel
import com.freeomr.scanscore.domain.model.ResultMessageTemplate

/**
 * Private SharedPreferences persistence for per-coaching result message templates,
 * coaching contact info (phone & address), preferred send channel (SMS / WhatsApp),
 * country code, and per-exam sent scan IDs.
 * Excluded from Google Drive auto-backup via backup_rules.xml.
 */
class ResultMessagePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readTemplate(workspaceId: Long): String {
        val saved = prefs.getString(keyTemplate(workspaceId), null)
        return if (saved.isNullOrBlank()) ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI else saved
    }

    fun saveTemplate(workspaceId: Long, template: String) {
        val clean = template.trim()
        if (clean.isEmpty() || clean == ResultMessageTemplate.DEFAULT_TEMPLATE_HINDI) {
            prefs.edit().remove(keyTemplate(workspaceId)).apply()
        } else {
            prefs.edit().putString(keyTemplate(workspaceId), clean).apply()
        }
    }

    fun readCoachingPhone(workspaceId: Long): String {
        val wsVal = prefs.getString(keyCoachingPhone(workspaceId), null)
            ?.let { FieldEncryptor.decrypt(it) }
            ?.takeIf { it.isNotBlank() }
        if (wsVal != null) return wsVal
        return prefs.getString(KEY_FALLBACK_ORG_PHONE, null)
            ?.let { FieldEncryptor.decrypt(it) }
            .orEmpty()
    }

    fun saveCoachingPhone(workspaceId: Long?, phone: String) {
        val clean = phone.trim()
        val encrypted = if (clean.isEmpty()) "" else FieldEncryptor.encrypt(clean)
        val editor = prefs.edit()
        if (workspaceId != null && workspaceId > 0L) {
            if (clean.isEmpty()) editor.remove(keyCoachingPhone(workspaceId))
            else editor.putString(keyCoachingPhone(workspaceId), encrypted)
        }
        if (clean.isEmpty()) editor.remove(KEY_FALLBACK_ORG_PHONE)
        else editor.putString(KEY_FALLBACK_ORG_PHONE, encrypted)
        editor.apply()
    }

    fun readCoachingAddress(workspaceId: Long): String {
        val wsVal = prefs.getString(keyCoachingAddress(workspaceId), null)
            ?.let { FieldEncryptor.decrypt(it) }
            ?.takeIf { it.isNotBlank() }
        if (wsVal != null) return wsVal
        return prefs.getString(KEY_FALLBACK_ORG_ADDRESS, null)
            ?.let { FieldEncryptor.decrypt(it) }
            .orEmpty()
    }

    fun saveCoachingAddress(workspaceId: Long?, address: String) {
        val clean = address.trim()
        val encrypted = if (clean.isEmpty()) "" else FieldEncryptor.encrypt(clean)
        val editor = prefs.edit()
        if (workspaceId != null && workspaceId > 0L) {
            if (clean.isEmpty()) editor.remove(keyCoachingAddress(workspaceId))
            else editor.putString(keyCoachingAddress(workspaceId), encrypted)
        }
        if (clean.isEmpty()) editor.remove(KEY_FALLBACK_ORG_ADDRESS)
        else editor.putString(KEY_FALLBACK_ORG_ADDRESS, encrypted)
        editor.apply()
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
    private fun keyCoachingPhone(workspaceId: Long) = "coaching_phone_ws_$workspaceId"
    private fun keyCoachingAddress(workspaceId: Long) = "coaching_address_ws_$workspaceId"
    private fun keySentIds(examId: Long) = "sent_exam_$examId"

    companion object {
        private const val PREFS_NAME = "scanscore_result_message_prefs"
        private const val KEY_DEFAULT_CHANNEL = "default_channel"
        private const val KEY_COUNTRY_CODE = "default_country_code"
        private const val KEY_FALLBACK_ORG_PHONE = "fallback_org_phone"
        private const val KEY_FALLBACK_ORG_ADDRESS = "fallback_org_address"
    }
}
