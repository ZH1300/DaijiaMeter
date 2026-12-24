package com.example.daijiameter

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var template: Template

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        template = TemplateStore.load(this)

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener {
            finish()
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_settings
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    openTab(MainActivity::class.java)
                    true
                }
                R.id.nav_history -> {
                    openTab(HistoryActivity::class.java)
                    true
                }
                R.id.nav_settings -> true
                else -> false
            }
        }

        findViewById<LinearLayout>(R.id.rowStartPrice).setOnClickListener {
            editNumber("起步价（元）", template.startPrice) { v ->
                template.startPrice = v
                saveTemplate()
            }
        }
        findViewById<LinearLayout>(R.id.rowStartKm).setOnClickListener {
            editNumber("起步含公里（km）", template.startKm) { v ->
                template.startKm = v
                saveTemplate()
            }
        }
        findViewById<LinearLayout>(R.id.rowKmPrice).setOnClickListener {
            editNumber("超出后单价（元/公里）", template.kmPrice) { v ->
                template.kmPrice = v
                saveTemplate()
            }
        }
        findViewById<LinearLayout>(R.id.rowWaitPrice).setOnClickListener {
            editNumber("等候费（元/分钟）", template.waitPricePerMin) { v ->
                template.waitPricePerMin = v
                saveTemplate()
            }
        }
        findViewById<LinearLayout>(R.id.rowNightAndLongTrip).setOnClickListener {
            showNightAndLongTripDialog()
        }

        val swKeepOn = findViewById<MaterialSwitch>(R.id.switchKeepScreenOn)
        swKeepOn.isChecked = AppPrefs.isKeepScreenOn(this)
        swKeepOn.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setKeepScreenOn(this, checked)
        }

        val swVoice = findViewById<MaterialSwitch>(R.id.switchVoice)
        swVoice.isChecked = AppPrefs.isVoiceEnabled(this)
        swVoice.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setVoiceEnabled(this, checked)
        }
    }

    override fun onResume() {
        super.onResume()
        template = TemplateStore.load(this)
        refreshValues()
    }

    private fun refreshValues() {
        findViewById<TextView>(R.id.tvStartPrice).text =
            "${formatNum(template.startPrice)} 元"
        findViewById<TextView>(R.id.tvStartKm).text =
            "${formatNum(template.startKm)} 公里"
        findViewById<TextView>(R.id.tvKmPrice).text =
            "${formatNum(template.kmPrice)} 元/公里"
        findViewById<TextView>(R.id.tvWaitPrice).text =
            "${formatNum(template.waitPricePerMin)} 元/分钟"
        findViewById<TextView>(R.id.tvNightAndLongTrip).text =
            if (template.nightEnabled) "夜间 ${formatNum(template.nightSurcharge)}元" else "未启用"
    }

    private fun editNumber(label: String, current: Double, onSaved: (Double) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(current.toString())
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(label)
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val v = input.text.toString().toDoubleOrNull()
                if (v == null || v < 0.0) {
                    Toast.makeText(this, "请输入有效数字", Toast.LENGTH_SHORT).show()
                } else {
                    onSaved(v)
                }
            }
            .show()
    }

    private fun showNightAndLongTripDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }

        val inputNight = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "夜间固定加价（元）"
            setText(template.nightSurcharge.toString())
        }
        val inputThreshold = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "远途阈值（km）"
            setText(template.longTripThresholdKm.toString())
        }
        val inputLongPrice = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "远途每 10km 加价（元）"
            setText(template.longTripPricePer10Km.toString())
        }

        container.addView(inputNight)
        container.addView(inputThreshold)
        container.addView(inputLongPrice)

        MaterialAlertDialogBuilder(this)
            .setTitle("夜间 / 远途加价")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                template.nightSurcharge = inputNight.text.toString().toDoubleOrNull()
                    ?: template.nightSurcharge
                template.longTripThresholdKm = inputThreshold.text.toString().toDoubleOrNull()
                    ?: template.longTripThresholdKm
                template.longTripPricePer10Km = inputLongPrice.text.toString().toDoubleOrNull()
                    ?: template.longTripPricePer10Km
                template.nightEnabled = true
                template.longTripEnabled = true
                saveTemplate()
            }
            .show()
    }

    private fun saveTemplate() {
        TemplateStore.save(this, template)
        refreshValues()
        Toast.makeText(this, "已保存计费规则", Toast.LENGTH_SHORT).show()
    }

    private fun openTab(target: Class<*>) {
        val intent = Intent(this, target)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(intent)
        overridePendingTransition(0, 0)
        finish()
    }

    private fun formatNum(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}