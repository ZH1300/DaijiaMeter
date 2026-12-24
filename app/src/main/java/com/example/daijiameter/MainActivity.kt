package com.example.daijiameter

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.TemplateStore
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, TripActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        val t = TemplateStore.load(this)
        findViewById<TextView>(R.id.templateSummary).text =
            "${t.name} · 起步 ${t.startPrice} 元 / ${t.startKm} km"
        findViewById<TextView>(R.id.templateDetail).text =
            "里程 ${t.kmPrice} 元/km · 免费等候 ${t.freeWaitMin} 分钟 · 等候 ${t.waitPricePerMin} 元/分\n" +
                "夜间加价 ${if (t.nightEnabled) "${t.nightSurcharge} 元" else "未启用"} · " +
                "远途 ${if (t.longTripEnabled) "超 ${t.longTripThresholdKm}km 每 10km +${t.longTripPricePer10Km} 元" else "未启用"}"
    }
}