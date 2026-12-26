package com.example.daijiameter.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

object TemplateStore {
    private const val FILE = "templates.json"

    private data class Store(
        var selectedId: String,
        val items: MutableList<Template>
    )

    private fun defaultStore(): Store {
        val t = Template(id = UUID.randomUUID().toString())
        return Store(t.id, mutableListOf(t))
    }

    @Synchronized
    private fun readStore(context: Context): Store {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) {
            val s = defaultStore()
            writeStore(context, s)
            return s
        }
        return try {
            val root = JSONObject(f.readText())
            if (root.has("items")) {
                val arr = root.optJSONArray("items") ?: JSONArray()
                val items = mutableListOf<Template>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = Template.fromJson(o)
                    val ensured = if (t.id.isBlank()) t.copy(id = UUID.randomUUID().toString()) else t
                    items.add(ensured)
                }
                if (items.isEmpty()) {
                    items.add(Template(id = UUID.randomUUID().toString()))
                }
                var selectedId = root.optString("selectedId", "")
                if (items.none { it.id == selectedId }) {
                    selectedId = items.first().id
                }
                Store(selectedId, items)
            } else {
                val t = Template.fromJson(root)
                val ensured = if (t.id.isBlank()) t.copy(id = UUID.randomUUID().toString()) else t
                val store = Store(ensured.id, mutableListOf(ensured))
                writeStore(context, store)
                store
            }
        } catch (e: Exception) {
            defaultStore()
        }
    }

    @Synchronized
    private fun writeStore(context: Context, store: Store) {
        val root = JSONObject()
        root.put("selectedId", store.selectedId)
        val arr = JSONArray()
        for (t in store.items) {
            arr.put(t.toJson())
        }
        root.put("items", arr)
        File(context.filesDir, FILE).writeText(root.toString())
    }

    @Synchronized
    fun list(context: Context): List<Template> {
        return readStore(context).items.toList()
    }

    @Synchronized
    fun getById(context: Context, id: String): Template? {
        if (id.isBlank()) return null
        return readStore(context).items.firstOrNull { it.id == id }
    }

    @Synchronized
    fun selectedId(context: Context): String {
        return readStore(context).selectedId
    }

    @Synchronized
    fun load(context: Context): Template {
        val store = readStore(context)
        return store.items.firstOrNull { it.id == store.selectedId } ?: store.items.first()
    }

    @Synchronized
    fun save(context: Context, template: Template): Template {
        val store = readStore(context)
        val saved = if (template.id.isBlank()) {
            template.copy(id = UUID.randomUUID().toString())
        } else {
            template
        }
        val index = store.items.indexOfFirst { it.id == saved.id }
        if (index >= 0) {
            store.items[index] = saved
        } else {
            store.items.add(saved)
        }
        store.selectedId = saved.id
        writeStore(context, store)
        return saved
    }

    @Synchronized
    fun createFrom(context: Context, base: Template): Template {
        val store = readStore(context)
        val t = base.copy(
            id = UUID.randomUUID().toString(),
            name = "${base.name} 副本"
        )
        store.items.add(t)
        store.selectedId = t.id
        writeStore(context, store)
        return t
    }

    @Synchronized
    fun select(context: Context, id: String) {
        if (id.isBlank()) return
        val store = readStore(context)
        if (store.items.any { it.id == id }) {
            store.selectedId = id
            writeStore(context, store)
        }
    }

    @Synchronized
    fun delete(context: Context, id: String): Boolean {
        val store = readStore(context)
        if (store.items.size <= 1) return false
        val removed = store.items.removeAll { it.id == id }
        if (!removed) return false
        if (store.selectedId == id || store.items.none { it.id == store.selectedId }) {
            store.selectedId = store.items.first().id
        }
        writeStore(context, store)
        return true
    }
}