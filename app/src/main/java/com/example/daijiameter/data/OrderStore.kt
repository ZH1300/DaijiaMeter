package com.example.daijiameter.data

import android.content.Context
import org.json.JSONArray
import java.io.File

object OrderStore {
    private const val FILE = "orders.json"

    @Synchronized
    fun load(context: Context): MutableList<OrderRecord> {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(f.readText())
            val list = mutableListOf<OrderRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(OrderRecord.fromJson(o))
            }
            list
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun append(context: Context, record: OrderRecord) {
        val list = load(context)
        list.add(record)
        saveList(context, list)
    }

    @Synchronized
    fun updateLocationNames(
        context: Context,
        orderId: String,
        startName: String?,
        endName: String?
    ) {
        if (orderId.isBlank()) return
        val list = load(context)
        var changed = false

        for (i in list.indices) {
            val o = list[i]
            if (o.id == orderId) {
                val newStart = if (!startName.isNullOrBlank()) startName else o.startName
                val newEnd = if (!endName.isNullOrBlank()) endName else o.endName
                if (newStart != o.startName || newEnd != o.endName) {
                    list[i] = o.copy(startName = newStart, endName = newEnd)
                    changed = true
                }
                break
            }
        }

        if (changed) {
            saveList(context, list)
        }
    }

    @Synchronized
    fun deleteById(context: Context, orderId: String) {
        if (orderId.isBlank()) return
        val list = load(context)
        val removed = list.removeAll { it.id == orderId }
        if (removed) {
            saveList(context, list)
        }
    }

    @Synchronized
    fun clear(context: Context) {
        File(context.filesDir, FILE).writeText("[]")
    }

    private fun saveList(context: Context, list: List<OrderRecord>) {
        val arr = JSONArray()
        for (o in list) arr.put(o.toJson())
        File(context.filesDir, FILE).writeText(arr.toString())
    }
}