package com.hc05.companion.network

import android.content.Context
import com.hc05.companion.core.p2p.NoticePayload
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Notices an ANM sent to this ASHA phone. Kept on the phone (last 50); [unread] drives the pop-up. */
object NoticeStore {
    data class Notice(val id: String, val title: String, val body: String, val important: Boolean, val from: String, val at: Long, val read: Boolean)

    val all = MutableStateFlow<List<Notice>>(emptyList())
    private const val FILE = "hc_notices"; private const val KEY = "list"; private const val KEEP = 50

    fun load(c: Context) { all.value = parse(c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()) }

    @Synchronized fun add(c: Context, p: NoticePayload, from: String) {
        val ctx = c.applicationContext
        val cur = parse(ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty())
        if (cur.any { it.id == p.noticeId }) { all.value = cur; return }
        save(ctx, (cur + Notice(p.noticeId, p.title, p.body, p.important, from, p.at, false)).takeLast(KEEP))
    }

    @Synchronized fun markRead(c: Context, id: String) {
        val ctx = c.applicationContext
        save(ctx, parse(ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, "[]").orEmpty()).map { if (it.id == id) it.copy(read = true) else it })
    }

    private fun save(ctx: Context, list: List<Notice>) {
        val arr = JSONArray(); list.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.title).put("b", it.body).put("i", it.important).put("f", it.from).put("a", it.at).put("r", it.read)) }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply(); all.value = list
    }

    private fun parse(s: String): List<Notice> = runCatching {
        val a = JSONArray(s); (0 until a.length()).map { val o = a.getJSONObject(it); Notice(o.getString("id"), o.getString("t"), o.getString("b"), o.getBoolean("i"), o.getString("f"), o.getLong("a"), o.getBoolean("r")) }
    }.getOrDefault(emptyList())
}
