package com.freeomr.scanscore.data.local

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser

data class AnswerKeyDraft(
    val answers: Map<Int, Int>,
    val topicTags: Map<Int, String>,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Persists unsaved Answer Key edits privately on-device per (examId, setCode) so pressing Back,
 * switching Set tabs, scanning a Key Sheet, or process recreation never loses work in progress.
 * Uses manual JsonObject encode/decode to remain immune to R8 generic type stripping.
 */
class AnswerKeyDraftStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveDraft(
        examId: Long,
        setCode: String,
        answers: Map<Int, Int>,
        topicTags: Map<Int, String>
    ) {
        val key = draftKey(examId, setCode)
        val encoded = encodeDraftJson(answers, topicTags, System.currentTimeMillis())
        prefs.edit().putString(key, encoded).apply()
    }

    fun loadDraft(examId: Long, setCode: String): AnswerKeyDraft? {
        val raw = prefs.getString(draftKey(examId, setCode), null) ?: return null
        return decodeDraftJson(raw)
    }

    fun hasDraft(examId: Long, setCode: String): Boolean =
        prefs.contains(draftKey(examId, setCode))

    fun clearDraft(examId: Long, setCode: String) {
        prefs.edit().remove(draftKey(examId, setCode)).apply()
    }

    companion object {
        private const val PREFS_NAME = "scanscore_answer_key_drafts"

        private fun draftKey(examId: Long, setCode: String): String =
            "draft_${examId}_${setCode.trim().uppercase().ifBlank { "A" }}"

        internal fun encodeDraftJson(
            answers: Map<Int, Int>,
            topicTags: Map<Int, String>,
            updatedAt: Long = System.currentTimeMillis()
        ): String {
            val root = JsonObject()
            val ansObj = JsonObject()
            answers.toSortedMap().forEach { (q, opt) ->
                ansObj.addProperty(q.toString(), opt)
            }
            val topicsObj = JsonObject()
            topicTags.toSortedMap().forEach { (q, tag) ->
                if (tag.isNotBlank()) topicsObj.addProperty(q.toString(), tag)
            }
            root.add("answers", ansObj)
            root.add("topics", topicsObj)
            root.addProperty("updatedAt", updatedAt)
            return root.toString()
        }

        internal fun decodeDraftJson(json: String): AnswerKeyDraft? {
            if (json.isBlank()) return null
            return runCatching {
                val root = JsonParser.parseString(json)
                if (!root.isJsonObject) return@runCatching null
                val obj = root.asJsonObject
                val answers = LinkedHashMap<Int, Int>()
                obj.get("answers")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (k, v) ->
                    val q = k.toIntOrNull() ?: return@forEach
                    val opt = runCatching { v.asInt }.getOrNull() ?: return@forEach
                    answers[q] = opt
                }
                val topics = LinkedHashMap<Int, String>()
                obj.get("topics")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (k, v) ->
                    val q = k.toIntOrNull() ?: return@forEach
                    val tag = runCatching { v.asString }.getOrNull()?.trim().orEmpty()
                    if (tag.isNotEmpty()) topics[q] = tag
                }
                val updatedAt = obj.get("updatedAt")
                    ?.takeIf { it.isJsonPrimitive }
                    ?.let { runCatching { it.asLong }.getOrNull() }
                    ?: 0L
                AnswerKeyDraft(answers = answers, topicTags = topics, updatedAt = updatedAt)
            }.getOrNull()
        }
    }
}
