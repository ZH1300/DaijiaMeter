package com.example.daijiameter

import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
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
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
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
            editNumber(
                title = "修改起步价",
                hint = "金额（元）",
                helper = "每次代驾的基础起步费用",
                current = template.startPrice
            ) { v ->
                template.startPrice = v
                saveTemplate()
            }
        }

        findViewById<LinearLayout>(R.id.rowStartKm).setOnClickListener {
            editNumber(
                title = "修改起步含公里",
                hint = "公里数（km）",
                helper = "起步价包含的行驶公里数",
                current = template.startKm
            ) { v ->
                template.startKm = v
                saveTemplate()
            }
        }

        findViewById<LinearLayout>(R.id.rowKmPrice).setOnClickListener {
            editNumber(
                title = "修改超出里程单价",
                hint = "单价（元/公里）",
                helper = "超出起步里程后的每公里单价",
                current = template.kmPrice
            ) { v ->
                template.kmPrice = v
                saveTemplate()
            }
        }

        findViewById<LinearLayout>(R.id.rowWaitPrice).setOnClickListener {
            editNumber(
                title = "修改等候费单价",
                hint = "单价（元/分钟）",
                helper = "超出免费等候后的每分钟费用",
                current = template.waitPricePerMin
            ) { v ->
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

        val nightText = if (template.nightEnabled) {
            "夜间 +${formatNum(template.nightSurcharge)} 元"
        } else {
            "夜间未启用"
        }
        val longTripText = if (template.longTripEnabled) {
            "远途超 ${formatNum(template.longTripThresholdKm)} km 每 10km +${formatNum(template.longTripPricePer10Km)} 元"
        } else {
            "远途未启用"
        }
        findViewById<TextView>(R.id.tvNightAndLongTrip).text = "$nightText\n$longTripText"
    }

    private fun editNumber(
        title: String,
        hint: String,
        helper: String,
        current: Double,
        onSaved: (Double) -> Unit
    ) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_number, null)
        val til = view.findViewById<TextInputLayout>(R.id.tilEditNumber)
        val et = view.findViewById<TextInputEditText>(R.id.etEditNumber)

        til.hint = hint
        til.helperText = helper
        et.setText(formatEditValue(current))
        et.setSelection(et.text?.length ?: 0)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val raw = et.text?.toString()?.trim().orEmpty()
                val v = raw.toDoubleOrNull()
                if (v == null || v < 0.0) {
                    til.error = "请输入有效的大于等于 0 的数字"
                } else {
                    til.error = null
                    onSaved(v)
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun showNightAndLongTripDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_night_long_trip, null)
        val swNight = view.findViewById<MaterialSwitch>(R.id.swNightEnabled)
        val tilNight = view.findViewById<TextInputLayout>(R.id.tilNightSurcharge)
        val etNight = view.findViewById<TextInputEditText>(R.id.etNightSurcharge)

        val swLongTrip = view.findViewById<MaterialSwitch>(R.id.swLongTripEnabled)
        val tilThreshold = view.findViewById<TextInputLayout>(R.id.tilLongTripThreshold)
        val etThreshold = view.findViewById<TextInputEditText>(R.id.etLongTripThreshold)
        val tilPrice = view.findViewById<TextInputLayout>(R.id.tilLongTripPrice)
        val etPrice = view.findViewById<TextInputEditText>(R.id.etLongTripPrice)

        swNight.isChecked = template.nightEnabled
        etNight.setText(formatEditValue(template.nightSurcharge))

        swLongTrip.isChecked = template.longTripEnabled
        etThreshold.setText(formatEditValue(template.longTripThresholdKm))
        etPrice.setText(formatEditValue(template.longTripPricePer10Km))

        fun syncEnabledState() {
            tilNight.isEnabled = swNight.isChecked
            etNight.isEnabled = swNight.isChecked
            tilThreshold.isEnabled = swLongTrip.isChecked
            etThreshold.isEnabled = swLongTrip.isChecked
            tilPrice.isEnabled = swLongTrip.isChecked
            etPrice.isEnabled = swLongTrip.isChecked
        }
        syncEnabledState()

        swNight.setOnCheckedChangeListener { _, _ -> syncEnabledState() }
        swLongTrip.setOnCheckedChangeListener { _, _ -> syncEnabledState() }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("夜间 / 远途加价")
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                var valid = true

                val nightEnabled = swNight.isChecked
                val nightSurcharge = etNight.text?.toString()?.trim().orEmpty().toDoubleOrNull()
                if (nightEnabled) {
                    if (nightSurcharge == null || nightSurcharge < 0.0) {
                        tilNight.error = "请输入有效金额"
                        valid = false
                    } else {
                        tilNight.error = null
                    }
                }

                val longTripEnabled = swLongTrip.isChecked
                val threshold = etThreshold.text?.toString()?.trim().orEmpty().toDoubleOrNull()
                val longPrice = etPrice.text?.toString()?.trim().orEmpty().toDoubleOrNull()
                if (longTripEnabled) {
                    if (threshold == null || threshold <= 0.0) {
                        tilThreshold.error = "请输入大于 0 的阈值"
                        valid = false
                    } else {
                        tilThreshold.error = null
                    }
                    if (longPrice == null || longPrice < 0.0) {
                        tilPrice.error = "请输入有效金额"
                        valid = false
                    } else {
                        tilPrice.error = null
                    }
                }

                if (!valid) return@setOnClickListener

                template.nightEnabled = nightEnabled
                if (nightSurcharge != null) template.nightSurcharge = nightSurcharge

                template.longTripEnabled = longTripEnabled
                if (threshold != null) template.longTripThresholdKm = threshold
                if (longPrice != null) template.longTripPricePer10Km = longPrice

                saveTemplate()
                dialog.dismiss()
            }
        }
        dialog.show()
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

    private fun formatEditValue(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }

    private fun formatNum(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }
}