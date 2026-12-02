package com.mineclean.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Small persistent list of exported videos shown on the home screen. */
class RecentStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("recent", Context.MODE_PRIVATE)

    fun load(): List<RecentProject> = try {
        val arr = JSONArray(prefs.getString("items", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RecentProject(o.getString("name"), o.getString("uri"), o.getLong("time"), o.getInt("w"), o.getInt("h"))
        }
    } catch (e: Exception) { emptyList() }

    fun add(p: RecentProject) {
        val all = (listOf(p) + load()).take(10)
        val arr = JSONArray()
        all.forEach {
            arr.put(JSONObject().put("name", it.name).put("uri", it.outputUri)
                .put("time", it.timeMs).put("w", it.width).put("h", it.height))
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }
}
