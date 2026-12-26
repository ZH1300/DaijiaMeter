package com.example.daijiameter

import android.app.TimePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.util.DebugLog
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class TemplateEditActivity : AppCompatActivity() {

    private lateinit var template: Template
    private var isNew: Boolean = false

    private lateinit var tilTemplateName: TextInputLayout
    private lateinit var etTemplateName: TextInputEditText
    private lateinit var tilDayStartPrice: TextInputLayout
    private lateinit var etDayStartPrice: TextInputEditText
    private lateinit var tilStartKm: TextInputLayout
    private lateinit var etStartKm: TextInputEditText
    private lateinit var tilDayKmPrice: TextInputLayout
    private lateinit var etDayKmPrice: TextInputEditText

    private lateinit var swNightEnabled: MaterialSwitch
    private lateinit var rowNightStartTime: View
    private lateinit var tvNightStartTime: android.widget.TextView
    private lateinit var rowNightEndTime: View
    private lateinit var tvNightEndTime: android.widget.TextView
    private lateinit var tilNightStartPrice: TextInputLayout
    private lateinit var etNightStartPrice: TextInputEditText
    private lateinit var tilNightKmPrice: TextInputLayout
    private lateinit var etNightKmPrice: TextInputEditText

    private lateinit var tilFreeWaitMin: TextInputLayout
    private lateinit var etFreeWaitMin: TextInputEditText
    private lateinit var tilWaitPrice: TextInputLayout
    private lateinit var etWaitPrice: TextInputEditText
    private lateinit var swLongTripEnabled: MaterialSwitch
    private lateinit var tilLongTripThreshold: TextInputLayout
    private lateinit var etLongTripThreshold: TextInputEditText
    private lateinit var tilLongTripPrice: TextInputLayout
    private lateinit var etLongTripPrice: TextInputEditText

    private var nightStartHour = 22
    private var nightStartMinute = 0
    private var nightEndHour = 6
    private var nightEndMinute = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_template_edit)

        val id = intent.getStringExtra(EXTRA_TEMPLATE_ID).orEmpty()
        val forceNew = intent.getBooleanExtra(EXTRA_NEW_TEMPLATE, false)
        isNew = forceNew || id.isBlank()

        template = if (isNew) {
            Template()
        } else {
            val found = TemplateStore.getById(this, id)
            if (found == null) {
                DebugLog.e(this, "TemplateEdit", "template not found id=$id")
                Toast.makeText(this, "模板不存在", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            found
        }

        DebugLog.i(
            this,
            "TemplateEdit",
            "open isNew=$isNew, id=${template.id}, name=${template.name}"
        )

        bindViews()
        setupToolbar()
        setupTimeRows()

        if (savedInstanceState != null) {
            nightStartHour = savedInstanceState.getInt(KEY_NS_H, template.nightStartHour)
            nightStartMinute = savedInstanceState.getInt(KEY_NS_M, template.nightStartMinute)
            nightEndHour = savedInstanceState.getInt(KEY_NE_H, template.nightEndHour)
            nightEndMinute = savedInstanceState.getInt(KEY_NE_M, template.nightEndMinute)
        } else {
            nightStartHour = template.nightStartHour
            nightStartMinute = template.nightStartMinute
            nightEndHour = template.nightEndHour
            nightEndMinute = template.nightEndMinute
        }

        populate()
        setupSwitches()

        findViewById<MaterialButton>(R.id.btnSaveTemplate).setOnClickListener {
            saveAndFinish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_NS_H, nightStartHour)
        outState.putInt(KEY_NS_M, nightStartMinute)
        outState.putInt(KEY_NE_H, nightEndHour)
        outState.putInt(KEY_NE_M, nightEndMinute)
    }

    private fun bindViews() {
        tilTemplateName = findViewById(R.id.tilTemplateName)
        etTemplateName = findViewById(R.id.etTemplateName)
        tilDayStartPrice = findViewById(R.id.tilDayStartPrice)
        etDayStartPrice = findViewById(R.id.etDayStartPrice)
        tilStartKm = findViewById(R.id.tilStartKm)
        etStartKm = findViewById(R.id.etStartKm)
        tilDayKmPrice = findViewById(R.id.tilDayKmPrice)
        etDayKmPrice = findViewById(R.id.etDayKmPrice)

        swNightEnabled = findViewById(R.id.swNightEnabled)
        rowNightStartTime = findViewById(R.id.rowNightStartTime)
        tvNightStartTime = findViewById(R.id.tvNightStartTime)
        rowNightEndTime = findViewById(R.id.rowNightEndTime)
        tvNightEndTime = findViewById(R.id.tvNightEndTime)
        tilNightStartPrice = findViewById(R.id.tilNightStartPrice)
        etNightStartPrice = findViewById(R.id.etNightStartPrice)
        tilNightKmPrice = findViewById(R.id.tilNightKmPrice)
        etNightKmPrice = findViewById(R.id.etNightKmPrice)

        tilFreeWaitMin = findViewById(R.id.tilFreeWaitMin)
        etFreeWaitMin = findViewById(R.id.etFreeWaitMin)
        tilWaitPrice = findViewById(R.id.tilWaitPrice)
        etWaitPrice = findViewById(R.id.etWaitPrice)
        swLongTripEnabled = findViewById(R.id.swLongTripEnabled)
        tilLongTripThreshold = findViewById(R.id.tilLongTripThreshold)
        etLongTripThreshold = findViewById(R.id.etLongTripThreshold)
        tilLongTripPrice = findViewById(R.id.tilLongTripPrice)
        etLongTripPrice = findViewById(R.id.etLongTripPrice)
    }

    private fun setupToolbar() {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.title = if (isNew) "新建计费模板" else "编辑计费模板"
        toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupTimeRows() {
        rowNightStartTime.setOnClickListener {
            TimePickerDialog(
                this,
                { _, h, m ->
                    nightStartHour = h
                    nightStartMinute = m
                    updateTimeLabels()
                    DebugLog.i(
                        this,
                        "TemplateEdit",
                        "nightStartTime set ${formatTime(h, m)}"
                    )
                },
                nightStartHour,
                nightStartMinute,
                true
            ).show()
        }

        rowNightEndTime.setOnClickListener {
            TimePickerDialog(
                this,
                { _, h, m ->
                    nightEndHour = h
                    nightEndMinute = m
                    updateTimeLabels()
                    DebugLog.i(
                        this,
                        "TemplateEdit",
                        "nightEndTime set ${formatTime(h, m)}"
                    )
                },
                nightEndHour,
                nightEndMinute,
                true
            ).show()
        }
    }

    private fun setupSwitches() {
        swNightEnabled.setOnCheckedChangeListener { _, _ -> syncNightEnabled() }
        swLongTripEnabled.setOnCheckedChangeListener { _, _ -> syncLongTripEnabled() }
    }

    private fun populate() {
        etTemplateName.setText(template.name)
        etDayStartPrice.setText(formatEditValue(template.dayStartPrice))
        etStartKm.setText(formatEditValue(template.startKm))
        etDayKmPrice.setText(formatEditValue(template.dayKmPrice))
        etNightStartPrice.setText(formatEditValue(template.nightStartPrice))
        etNightKmPrice.setText(formatEditValue(template.nightKmPrice))
        etFreeWaitMin.setText(formatEditValue(template.freeWaitMin))
        etWaitPrice.setText(formatEditValue(template.waitPricePerMin))
        etLongTripThreshold.setText(formatEditValue(template.longTripThresholdKm))
        etLongTripPrice.setText(formatEditValue(template.longTripPricePer10Km))

        swNightEnabled.isChecked = template.nightEnabled
        swLongTripEnabled.isChecked = template.longTripEnabled

        updateTimeLabels()
        syncNightEnabled()
        syncLongTripEnabled()
    }

    private fun updateTimeLabels() {
        tvNightStartTime.text = formatTime(nightStartHour, nightStartMinute)
        tvNightEndTime.text = formatTime(nightEndHour, nightEndMinute)
    }

    private fun syncNightEnabled() {
        val enabled = swNightEnabled.isChecked
        rowNightStartTime.isEnabled = enabled
        rowNightStartTime.alpha = if (enabled) 1f else 0.45f
        rowNightEndTime.isEnabled = enabled
        rowNightEndTime.alpha = if (enabled) 1f else 0.45f
        tilNightStartPrice.isEnabled = enabled
        etNightStartPrice.isEnabled = enabled
        tilNightKmPrice.isEnabled = enabled
        etNightKmPrice.isEnabled = enabled
    }

    private fun syncLongTripEnabled() {
        val enabled = swLongTripEnabled.isChecked
        tilLongTripThreshold.isEnabled = enabled
        etLongTripThreshold.isEnabled = enabled
        tilLongTripPrice.isEnabled = enabled
        etLongTripPrice.isEnabled = enabled
    }

    private fun saveAndFinish() {
        val name = etTemplateName.text?.toString()?.trim().orEmpty()
        if (name.isBlank()) {
            tilTemplateName.error = "模板名称不能为空"
            DebugLog.e(this, "TemplateEdit", "save failed: empty name")
            return
        }
        tilTemplateName.error = null

        val dayStart = parseNumber(etDayStartPrice, tilDayStartPrice, "白天起步价") ?: return
        val startKm = parseNumber(etStartKm, tilStartKm, "起步含公里") ?: return
        val dayKm = parseNumber(etDayKmPrice, tilDayKmPrice, "白天超出里程单价") ?: return
        val nightStartPrice = parseNumber(etNightStartPrice, tilNightStartPrice, "夜间起步价") ?: return
        val nightKm = parseNumber(etNightKmPrice, tilNightKmPrice, "夜间超出里程单价") ?: return
        val freeWait = parseNumber(etFreeWaitMin, tilFreeWaitMin, "免费等候分钟") ?: return
        val waitPrice = parseNumber(etWaitPrice, tilWaitPrice, "等候费单价") ?: return
        val threshold = parseNumber(etLongTripThreshold, tilLongTripThreshold, "远途阈值") ?: return
        val longTripPrice = parseNumber(etLongTripPrice, tilLongTripPrice, "远途每 10 公里加价") ?: return

        val nightEnabled = swNightEnabled.isChecked
        val longTripEnabled = swLongTripEnabled.isChecked

        if (nightEnabled) {
            val startTotal = nightStartHour * 60 + nightStartMinute
            val endTotal = nightEndHour * 60 + nightEndMinute
            if (startTotal == endTotal) {
                Toast.makeText(this, "夜间开始时间与结束时间不能相同", Toast.LENGTH_SHORT).show()
                DebugLog.e(this, "TemplateEdit", "save failed: night start == end")
                return
            }
        }
        if (longTripEnabled && threshold <= 0.0) {
            tilLongTripThreshold.error = "远途阈值需大于 0"
            DebugLog.e(this, "TemplateEdit", "save failed: threshold <= 0")
            return
        }
        tilLongTripThreshold.error = null

        val updated = template.copy(
            name = name,
            dayStartPrice = dayStart,
            startKm = startKm,
            dayKmPrice = dayKm,
            freeWaitMin = freeWait,
            waitPricePerMin = waitPrice,
            nightEnabled = nightEnabled,
            nightStartHour = nightStartHour,
            nightStartMinute = nightStartMinute,
            nightEndHour = nightEndHour,
            nightEndMinute = nightEndMinute,
            nightStartPrice = nightStartPrice,
            nightKmPrice = nightKm,
            longTripEnabled = longTripEnabled,
            longTripThresholdKm = threshold,
            longTripPricePer10Km = longTripPrice
        )

        val currentSelected = TemplateStore.selectedId(this)
        val shouldSelect = isNew || updated.id == currentSelected
        val saved = TemplateStore.save(this, updated, select = shouldSelect)

        DebugLog.i(
            this,
            "TemplateEdit",
            "saved id=${saved.id}, name=${saved.name}, isNew=$isNew, select=$shouldSelect, " +
                "nightEnabled=${saved.nightEnabled}, nightRange=${saved.nightRangeText()}"
        )

        Toast.makeText(this, "计费模板已保存", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun parseNumber(
        et: TextInputEditText,
        til: TextInputLayout,
        label: String
    ): Double? {
        val raw = et.text?.toString()?.trim().orEmpty()
        val v = raw.toDoubleOrNull()
        if (v == null || v < 0.0) {
            til.error = "请输入有效的${label}"
            et.requestFocus()
            DebugLog.e(this, "TemplateEdit", "invalid number for $label raw=$raw")
            return null
        }
        til.error = null
        return v
    }

    private fun formatEditValue(v: Double): String {
        return if (v % 1.0 == 0.0) {
            v.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", v)
        }
    }

    private fun formatTime(hour: Int, minute: Int): String {
        return String.format(Locale.US, "%02d:%02d", hour, minute)
    }

    companion object {
        const val EXTRA_TEMPLATE_ID = "extra_template_id"
        const val EXTRA_NEW_TEMPLATE = "extra_new_template"
        private const val KEY_NS_H = "ns_h"
        private const val KEY_NS_M = "ns_m"
        private const val KEY_NE_H = "ne_h"
        private const val KEY_NE_M = "ne_m"
    }
}