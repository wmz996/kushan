package com.kushan.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BookmarkFolder(val id: String, val name: String, val parentId: String = "")

/**
 * Folder metadata is kept separately from bookmark records so existing bookmark
 * JSON imports and older installations remain readable.
 */
object BookmarkFolders {
    private const val FILE = "bookmark_folders"
    private const val ASSIGNMENTS = "bookmark_folder_assignments"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("bookmark_folders", Context.MODE_PRIVATE)

    fun all(context: Context): List<BookmarkFolder> {
        val raw = prefs(context).getString(FILE, "[]") ?: "[]"
        val result = mutableListOf<BookmarkFolder>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val name = o.optString("name")
                val parent = o.optString("parentId")
                if (id.isNotBlank() && name.isNotBlank()) {
                    result.add(BookmarkFolder(id, name, parent))
                }
            }
        } catch (_: Exception) { }
        val ids = result.map { it.id }.toSet()
        return result.map { if (it.parentId.isNotBlank() && it.parentId !in ids) it.copy(parentId = "") else it }
    }

    private fun save(context: Context, folders: List<BookmarkFolder>) {
        val arr = JSONArray()
        folders.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("parentId", it.parentId)) }
        prefs(context).edit().putString(FILE, arr.toString()).apply()
    }

    fun folderFor(context: Context, url: String): String =
        try { JSONObject(prefs(context).getString(ASSIGNMENTS, "{}") ?: "{}").optString(url) }
        catch (_: Exception) { "" }

    fun assign(context: Context, url: String, folderId: String) {
        val folders = all(context)
        if (folderId.isNotBlank() && folders.none { it.id == folderId }) return
        val map = try { JSONObject(prefs(context).getString(ASSIGNMENTS, "{}") ?: "{}") }
                  catch (_: Exception) { JSONObject() }
        if (folderId.isBlank()) map.remove(url) else map.put(url, folderId)
        prefs(context).edit().putString(ASSIGNMENTS, map.toString()).apply()
    }

    fun create(context: Context, name: String, parentId: String = ""): BookmarkFolder? {
        val clean = name.trim().take(60)
        if (clean.isBlank()) return null
        val folders = all(context)
        if (parentId.isNotBlank() && folders.none { it.id == parentId }) return null
        if (folders.any { it.parentId == parentId && it.name.equals(clean, true) }) return null
        val folder = BookmarkFolder(UUID.randomUUID().toString(), clean, parentId)
        save(context, folders + folder)
        return folder
    }

    fun rename(context: Context, id: String, name: String): Boolean {
        val clean = name.trim().take(60)
        if (clean.isBlank()) return false
        val folders = all(context)
        if (folders.none { it.id == id }) return false
        val target = folders.first { it.id == id }
        if (folders.any { it.id != id && it.parentId == target.parentId && it.name.equals(clean, true) }) return false
        save(context, folders.map { if (it.id == id) it.copy(name = clean) else it })
        return true
    }

    /** Dissolve a folder: move its bookmarks and child folders to its parent. */
    fun dissolve(context: Context, id: String): Boolean {
        val folders = all(context)
        val target = folders.firstOrNull { it.id == id } ?: return false
        save(context, folders.filterNot { it.id == id }.map {
            if (it.parentId == id) it.copy(parentId = target.parentId) else it
        })
        val map = try { JSONObject(prefs(context).getString(ASSIGNMENTS, "{}") ?: "{}") }
                  catch (_: Exception) { JSONObject() }
        val keys = map.keys()
        val changed = mutableListOf<String>()
        while (keys.hasNext()) {
            val key = keys.next()
            if (map.optString(key) == id) changed.add(key)
        }
        changed.forEach { key ->
            if (target.parentId.isBlank()) map.remove(key) else map.put(key, target.parentId)
        }
        prefs(context).edit().putString(ASSIGNMENTS, map.toString()).apply()
        return true
    }

    /** Delete a folder and its descendants, optionally deleting assigned bookmarks too. */
    fun deleteTree(context: Context, id: String, deleteContents: Boolean): List<String> {
        val folders = all(context)
        if (folders.none { it.id == id }) return emptyList()
        val ids = mutableSetOf(id)
        var changed = true
        while (changed) {
            changed = false
            folders.filter { it.parentId in ids }.forEach { if (ids.add(it.id)) changed = true }
        }
        val map = try { JSONObject(prefs(context).getString(ASSIGNMENTS, "{}") ?: "{}") }
                  catch (_: Exception) { JSONObject() }
        val keys = map.keys()
        val urls = mutableListOf<String>()
        while (keys.hasNext()) {
            val key = keys.next()
            if (map.optString(key) in ids) {
                urls.add(key)
                map.remove(key)
            }
        }
        save(context, folders.filterNot { it.id in ids })
        prefs(context).edit().putString(ASSIGNMENTS, map.toString()).apply()
        if (deleteContents) urls.forEach { Bookmarks.remove(context, it) }
        return urls
    }
}
