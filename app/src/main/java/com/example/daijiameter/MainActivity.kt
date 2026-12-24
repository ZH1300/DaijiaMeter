package com.example.daijiameter

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.TemplateStore
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, TripActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnHistory).setOnClickListener {
            openTab(HistoryActivity::class.java)
        }
        findViewById<MaterialButton>(R.id.btnSettings).setOnClickListener {
            openTab(SettingsActivity::class.java)
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_home
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_history -> {
                    openTab(HistoryActivity::class.java)
                    true
                }
                R.id.nav_settings -> {
                    openTab(SettingsActivity::class.java)
                    true
                }
                else -> false
            }
        }
    }

    private fun openTab(target: Class<*>) {
        val intent = Intent(this, target)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        overridePendingTransition(0, 0)
        finish()
    }

    override fun onResume() {
        super.onResume()
        val t = TemplateStore.load(this)
        findViewById<TextView>(R.id.tvTemplateName).text =
            "${t.name} · 起步 ${t.startPrice} 元 / ${t.startKm} km"
        findViewById<TextView>(R.id.tvTemplateDetail).text =
            "里程 ${t.kmPrice} 元/km · 免费等候 ${t.freeWaitMin} 分钟 · 等候 ${t.waitPricePerMin} 元/分\n" +
                "夜间加价 ${if (t.nightEnabled) "${t.nightSurcharge} 元" else "未启用"} · " +
                "远途 ${if (t.longTripEnabled) "超 ${t.longTripThresholdKm}km 每 10km +${t.longTripPricePer10Km} 元" else "未启用"}"
    }
}