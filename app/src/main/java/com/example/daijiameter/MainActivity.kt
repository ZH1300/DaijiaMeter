package com.example.daijiameter

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.example.daijiameter.data.TemplateStore

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, TripActivity::class.java))
        }
        findViewById<Button>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        val t = TemplateStore.load(this)
        findViewById<TextView>(R.id.templateSummary).text =
            "${t.name}：起步 ${t.startPrice} 元/${t.startKm}km，里程 ${t.kmPrice} 元/km，等候 ${t.waitPricePerMin} 元/分"
    }
}