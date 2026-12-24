package com.example.daijiameter

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore

class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val t = TemplateStore.load(this)
        findViewById<EditText>(R.id.etName).setText(t.name)
        findViewById<EditText>(R.id.etStartPrice).setText(t.startPrice.toString())
        findViewById<EditText>(R.id.etStartKm).setText(t.startKm.toString())
        findViewById<EditText>(R.id.etKmPrice).setText(t.kmPrice.toString())
        findViewById<EditText>(R.id.etFreeWaitMin).setText(t.freeWaitMin.toString())
        findViewById<EditText>(R.id.etWaitPricePerMin).setText(t.waitPricePerMin.toString())
        findViewById<CheckBox>(R.id.cbNightEnabled).isChecked = t.nightEnabled
        findViewById<EditText>(R.id.etNightSurcharge).setText(t.nightSurcharge.toString())
        findViewById<CheckBox>(R.id.cbLongTripEnabled).isChecked = t.longTripEnabled
        findViewById<EditText>(R.id.etLongTripThresholdKm).setText(t.longTripThresholdKm.toString())
        findViewById<EditText>(R.id.etLongTripPricePer10Km).setText(t.longTripPricePer10Km.toString())

        findViewById<Button>(R.id.btnSaveTemplate).setOnClickListener {
            val newTemplate = Template(
                name = findViewById<EditText>(R.id.etName).text.toString().ifBlank { "默认模板" },
                startPrice = findViewById<EditText>(R.id.etStartPrice).doubleOr(28.0),
                startKm = findViewById<EditText>(R.id.etStartKm).doubleOr(5.0),
                kmPrice = findViewById<EditText>(R.id.etKmPrice).doubleOr(3.5),
                freeWaitMin = findViewById<EditText>(R.id.etFreeWaitMin).doubleOr(10.0),
                waitPricePerMin = findViewById<EditText>(R.id.etWaitPricePerMin).doubleOr(1.0),
                nightEnabled = findViewById<CheckBox>(R.id.cbNightEnabled).isChecked,
                nightSurcharge = findViewById<EditText>(R.id.etNightSurcharge).doubleOr(20.0),
                longTripEnabled = findViewById<CheckBox>(R.id.cbLongTripEnabled).isChecked,
                longTripThresholdKm = findViewById<EditText>(R.id.etLongTripThresholdKm).doubleOr(20.0),
                longTripPricePer10Km = findViewById<EditText>(R.id.etLongTripPricePer10Km).doubleOr(13.0)
            )
            TemplateStore.save(this, newTemplate)
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun EditText.doubleOr(default: Double): Double {
        return text.toString().toDoubleOrNull() ?: default
    }
}