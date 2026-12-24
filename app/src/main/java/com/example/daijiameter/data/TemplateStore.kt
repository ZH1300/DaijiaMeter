package com.example.daijiameter.data

import android.content.Context
import org.json.JSONObject
import java.io.File

object TemplateStore {
    private const val FILE = "templates.json"

    fun load(context: Context): Template {
        val f = File(context.filesDir, FILE)
        if (!f.exists()) return Template()
        return try {
            Template.fromJson(JSONObject(f.readText()))
        } catch (e: Exception) {
            Template()
        }
    }

    fun save(context: Context, template: Template) {
        File(context.filesDir, FILE).writeText(template.toJson().toString())
    }
}