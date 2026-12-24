package com.example.daijiameter

import android.app.Activity
import android.os.Bundle
import android.text.format.DateFormat
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.daijiameter.data.OrderStore
import java.util.Locale

class HistoryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val container = findViewById<LinearLayout>(R.id.listContainer)
        val orders = OrderStore.load(this).sortedByDescending { it.createdAt }

        if (orders.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "暂无订单"
                textSize = 16f
            })
        } else {
            for (o in orders) {
                val tv = TextView(this)
                tv.textSize = 15f
                tv.setPadding(0, 12, 0, 12)
                tv.text = String.format(
                    Locale.US,
                    "%s   %.2f 元   %.2f km   %s\n%s",
                    DateFormat.format("MM-dd HH:mm", o.createdAt),
                    o.total,
                    o.correctedKm,
                    if (o.night) "夜间" else "白天",
                    o.breakdownText
                )
                container.addView(
                    tv,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
        }

        findViewById<Button>(R.id.btnClear).setOnClickListener {
            OrderStore.clear(this)
            recreate()
        }
    }
}