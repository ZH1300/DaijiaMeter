package com.example.daijiameter.data

import android.content.Context
import org.json.JSONArray
import java.io.File

object OrderStore {
    private const val FILE = "orders.json"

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

    fun append(context: Context, record: OrderRecord) {
        val list = load(context)
        list.add(record)
        val arr = JSONArray()
        for (o in list) arr.put(o.toJson())
        File(context.filesDir, FILE).writeText(arr.toString())
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).writeText("[]")
    }
}