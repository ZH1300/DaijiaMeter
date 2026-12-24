package com.example.daijiameter

import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.daijiameter.data.OrderStore
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import java.util.Locale

class HistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener {
            finish()
        }

        val container = findViewById<LinearLayout>(R.id.listContainer)
        val orders = OrderStore.load(this).sortedByDescending { it.createdAt }

        findViewById<TextView>(R.id.tvSummaryCount).text = "${orders.size} 单"
        findViewById<TextView>(R.id.tvSummaryTotal).text =
            String.format(Locale.US, "¥ %.2f", orders.sumOf { it.total })

        if (orders.isEmpty()) {
            val tv = TextView(this).apply {
                text = "暂无订单"
                textSize = 15f
                setPadding(0, 24, 0, 24)
                setTextColor(getColor(R.color.text_secondary))
            }
            container.addView(tv)
        } else {
            val inflater = LayoutInflater.from(this)
            for (o in orders) {
                val itemView: View = inflater.inflate(R.layout.item_order, container, false)
                itemView.findViewById<TextView>(R.id.tvOrderTime).text =
                    DateFormat.format("yyyy-MM-dd HH:mm", o.createdAt)
                itemView.findViewById<TextView>(R.id.tvOrderTotal).text =
                    String.format(Locale.US, "¥ %.2f", o.total)
                itemView.findViewById<TextView>(R.id.tvOrderKm).text =
                    String.format(Locale.US, "%.2f km", o.correctedKm)
                itemView.findViewById<TextView>(R.id.tvOrderTag).text =
                    if (o.night) "夜间" else "白天"
                itemView.findViewById<TextView>(R.id.tvOrderDetail).text = o.breakdownText
                container.addView(itemView)
            }
        }

        findViewById<MaterialButton>(R.id.btnClear).setOnClickListener {
            OrderStore.clear(this)
            recreate()
        }
    }
}