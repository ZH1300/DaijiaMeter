package com.example.daijiameter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.daijiameter.data.Template
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.util.DebugLog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class SettingsFragment : Fragment() {

    private var template: Template = Template()
    private var templates: List<Template> = emptyList()
    private var activeDialog: AlertDialog? = null

    private var tvStartPrice: TextView? = null
    private var tvStartKm: TextView? = null
    private var tvKmPrice: TextView? = null
    private var tvWaitPrice: TextView? = null
    private var tvNightAndLongTrip: TextView? = null
    private var tvTemplateNameValue: TextView? = null
    private var templateListContainer: LinearLayout? = null
    private var layoutLogEntry: View? = null
    private var switchDebugLog: MaterialSwitch? = null

    private var aboutIconClicks = 0
    private var lastAboutClickTs = 0L
    private var aboutHintShown = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()

        tvStartPrice = view.findViewById(R.id.tvStartPrice)
        tvStartKm = view.findViewById(R.id.tvStartKm)
        tvKmPrice = view.findViewById(R.id.tvKmPrice)
        tvWaitPrice = view.findViewById(R.id.tvWaitPrice)
        tvNightAndLongTrip = view.findViewById(R.id.tvNightAndLongTrip)
        tvTemplateNameValue = view.findViewById(R.id.tvTemplateNameValue)
        templateListContainer = view.findViewById(R.id.templateListContainer)
        layoutLogEntry = view.findViewById(R.id.layoutLogEntry)
        switchDebugLog = view.findViewById(R.id.switchDebugLog)

        view.findViewById<LinearLayout>(R.id.rowTemplateName).setOnClickListener {
            editText(
                title = "模板名称",
                hint = "输入模板名称",
                helper = "用于区分不同计费场景",
                current = template.name
            ) { newName ->
                template.name = newName
                saveTemplate()
            }
        }

        view.findViewById<LinearLayout>(R.id.rowStartPrice).setOnClickListener {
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

        view.findViewById<LinearLayout>(R.id.rowStartKm).setOnClickListener {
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

        view.findViewById<LinearLayout>(R.id.rowKmPrice).setOnClickListener {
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

        view.findViewById<LinearLayout>(R.id.rowWaitPrice).setOnClickListener {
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

        view.findViewById<LinearLayout>(R.id.rowNightAndLongTrip).setOnClickListener {
            showNightAndLongTripDialog()
        }

        view.findViewById<View>(R.id.btnNewTemplate).setOnClickListener {
            editText(
                title = "新建模板",
                hint = "输入新模板名称",
                helper = "将复制当前模板的计费参数，可继续编辑",
                current = ""
            ) { newName ->
                val newTpl = template.copy(id = "", name = newName)
                TemplateStore.save(ctx, newTpl)
                reloadData()
                Toast.makeText(ctx, "已创建并切换到新模板", Toast.LENGTH_SHORT).show()
            }
        }

        view.findViewById<View>(R.id.btnDeleteTemplate).setOnClickListener {
            confirmDeleteTemplate()
        }

        val swKeepOn = view.findViewById<MaterialSwitch>(R.id.switchKeepScreenOn)
        swKeepOn.isChecked = AppPrefs.isKeepScreenOn(ctx)
        swKeepOn.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setKeepScreenOn(ctx, checked)
        }

        val swVoice = view.findViewById<MaterialSwitch>(R.id.switchVoice)
        swVoice.isChecked = AppPrefs.isVoiceEnabled(ctx)
        swVoice.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setVoiceEnabled(ctx, checked)
        }

        setupHiddenLogEntry(view, ctx)
        reloadData()
    }

    private fun setupHiddenLogEntry(view: View, ctx: Context) {
        val icon = view.findViewById<ImageView>(R.id.ivAboutIcon)
        val logEntry = layoutLogEntry ?: return
        val logSwitch = switchDebugLog ?: return

        logEntry.visibility = if (AppPrefs.isLogEntryUnlocked(ctx)) View.VISIBLE else View.GONE
        logSwitch.isChecked = AppPrefs.isLogEnabled(ctx)
        logSwitch.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setLogEnabled(ctx, checked)
            if (checked) {
                DebugLog.i(ctx, "Settings", "本地日志记录已开启")
            } else {
                DebugLog.i(ctx, "Settings", "本地日志记录已关闭")
            }
        }

        view.findViewById<View>(R.id.btnViewLog).setOnClickListener {
            showLogDialog(ctx)
        }

        view.findViewById<View>(R.id.btnClearLog).setOnClickListener {
            DebugLog.clear(ctx)
            Toast.makeText(ctx, "日志已清空", Toast.LENGTH_SHORT).show()
        }

        icon.setOnClickListener {
            if (AppPrefs.isLogEntryUnlocked(ctx)) {
                return@setOnClickListener
            }

            val now = System.currentTimeMillis()
            if (now - lastAboutClickTs > 2000L) {
                aboutIconClicks = 0
                aboutHintShown = false
            }
            lastAboutClickTs = now
            aboutIconClicks++

            if (aboutIconClicks == 5 && !aboutHintShown) {
                aboutHintShown = true
                Toast.makeText(ctx, "再点击 5 次开启日志入口", Toast.LENGTH_SHORT).show()
            }

            if (aboutIconClicks >= 10) {
                aboutIconClicks = 0
                aboutHintShown = false
                AppPrefs.setLogEntryUnlocked(ctx, true)
                logEntry.visibility = View.VISIBLE
                Toast.makeText(ctx, "已开启隐藏日志入口", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showLogDialog(ctx: Context) {
        val content = DebugLog.read(ctx).ifBlank {
            "暂无日志。请先开启“启用本地日志记录”，复现操作后再查看。"
        }

        val tv = TextView(ctx).apply {
            text = content
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val scroll = ScrollView(ctx).apply {
            addView(tv)
        }

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("运行日志")
            .setView(scroll)
            .setNegativeButton("关闭", null)
            .setNeutralButton("复制", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("daijia_log", content))
                Toast.makeText(ctx, "日志已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun reloadData() {
        val ctx = context ?: return
        templates = TemplateStore.list(ctx)
        template = TemplateStore.load(ctx)
        refreshTemplateList()
        refreshValues()
        layoutLogEntry?.visibility = if (AppPrefs.isLogEntryUnlocked(ctx)) View.VISIBLE else View.GONE
    }

    private fun refreshTemplateList() {
        val ctx = context ?: return
        val container = templateListContainer ?: return
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        for (t in templates) {
            val item = inflater.inflate(R.layout.item_template, container, false)
            item.findViewById<TextView>(R.id.tvTemplateItemName).text = t.name
            item.findViewById<TextView>(R.id.tvTemplateItemSummary).text =
                "起步 ${formatNum(t.startPrice)} 元含 ${formatNum(t.startKm)} km · 里程 ${formatNum(t.kmPrice)} 元/km · 等候 ${formatNum(t.waitPricePerMin)} 元/分"
            val badge = item.findViewById<TextView>(R.id.tvTemplateItemBadge)
            badge.visibility = if (t.id == template.id) View.VISIBLE else View.GONE

            item.setOnClickListener {
                if (t.id != template.id) {
                    TemplateStore.select(ctx, t.id)
                    reloadData()
                    Toast.makeText(ctx, "已切换到「${t.name}」", Toast.LENGTH_SHORT).show()
                }
            }
            container.addView(item)
        }
    }

    private fun confirmDeleteTemplate() {
        val ctx = context ?: return
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("删除模板")
            .setMessage("确定删除当前模板「${template.name}」吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                if (TemplateStore.delete(ctx, template.id)) {
                    reloadData()
                    Toast.makeText(ctx, "已删除当前模板", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, "至少保留一个模板", Toast.LENGTH_SHORT).show()
                }
            }
            .create()
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    override fun onResume() {
        super.onResume()
        reloadData()
    }

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        tvStartPrice = null
        tvStartKm = null
        tvKmPrice = null
        tvWaitPrice = null
        tvNightAndLongTrip = null
        tvTemplateNameValue = null
        templateListContainer = null
        layoutLogEntry = null
        switchDebugLog = null
        super.onDestroyView()
    }

    private fun refreshValues() {
        tvTemplateNameValue?.text = template.name
        tvStartPrice?.text = "${formatNum(template.startPrice)} 元"
        tvStartKm?.text = "${formatNum(template.startKm)} 公里"
        tvKmPrice?.text = "${formatNum(template.kmPrice)} 元/公里"
        tvWaitPrice?.text = "${formatNum(template.waitPricePerMin)} 元/分钟"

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
        tvNightAndLongTrip?.text = "$nightText\n$longTripText"
    }

    private fun editNumber(
        title: String,
        hint: String,
        helper: String,
        current: Double,
        onSaved: (Double) -> Unit
    ) {
        val ctx = context ?: return
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_edit_number, null)
        val til = view.findViewById<TextInputLayout>(R.id.tilEditNumber)
        val et = view.findViewById<TextInputEditText>(R.id.etEditNumber)

        til.hint = hint
        til.helperText = helper
        et.setText(formatEditValue(current))
        et.setSelection(et.text?.length ?: 0)

        val dialog = MaterialAlertDialogBuilder(ctx)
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
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun editText(
        title: String,
        hint: String,
        helper: String,
        current: String,
        onSaved: (String) -> Unit
    ) {
        val ctx = context ?: return
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_edit_text, null)
        val til = view.findViewById<TextInputLayout>(R.id.tilEditText)
        val et = view.findViewById<TextInputEditText>(R.id.etEditText)

        til.hint = hint
        til.helperText = helper
        et.setText(current)
        et.setSelection(et.text?.length ?: 0)

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val raw = et.text?.toString()?.trim().orEmpty()
                if (raw.isBlank()) {
                    til.error = "名称不能为空"
                } else if (raw.length > 24) {
                    til.error = "名称不能超过 24 个字"
                } else {
                    til.error = null
                    onSaved(raw)
                    dialog.dismiss()
                }
            }
        }
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun showNightAndLongTripDialog() {
        val ctx = context ?: return
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_night_long_trip, null)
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

        val dialog = MaterialAlertDialogBuilder(ctx)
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
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        activeDialog = dialog
        dialog.show()
    }

    private fun saveTemplate() {
        val ctx = context ?: return
        TemplateStore.save(ctx, template)
        reloadData()
        Toast.makeText(ctx, "已保存计费模板", Toast.LENGTH_SHORT).show()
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

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}