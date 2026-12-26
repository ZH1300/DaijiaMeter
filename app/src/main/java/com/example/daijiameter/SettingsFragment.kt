package com.example.daijiameter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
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
import java.util.Locale

class SettingsFragment : Fragment() {

    private var template: Template = Template()
    private var templates: List<Template> = emptyList()
    private var activeDialog: AlertDialog? = null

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

        templateListContainer = view.findViewById(R.id.templateListContainer)
        layoutLogEntry = view.findViewById(R.id.layoutLogEntry)
        switchDebugLog = view.findViewById(R.id.switchDebugLog)

        view.findViewById<TextView>(R.id.tvAppVersion)?.text =
            "版本号：v${BuildConfig.VERSION_NAME}"

        view.findViewById<View>(R.id.btnNewTemplate).setOnClickListener {
            DebugLog.i(ctx, "Settings", "new template clicked")
            startActivity(
                Intent(ctx, TemplateEditActivity::class.java)
                    .putExtra(TemplateEditActivity.EXTRA_NEW_TEMPLATE, true)
            )
        }

        view.findViewById<View>(R.id.btnDeleteTemplate).setOnClickListener {
            confirmDeleteCurrentTemplate()
        }

        val swKeepOn = view.findViewById<MaterialSwitch>(R.id.switchKeepScreenOn)
        swKeepOn.isChecked = AppPrefs.isKeepScreenOn(ctx)
        swKeepOn.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setKeepScreenOn(ctx, checked)
            DebugLog.i(ctx, "Settings", "keepScreenOn=$checked")
        }

        val swVoice = view.findViewById<MaterialSwitch>(R.id.switchVoice)
        swVoice.isChecked = AppPrefs.isVoiceEnabled(ctx)
        swVoice.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setVoiceEnabled(ctx, checked)
            DebugLog.i(ctx, "Settings", "voiceEnabled=$checked")
        }

        setupHiddenLogEntry(view, ctx)
        reloadData()
    }

    private fun openTemplateEditor(templateId: String) {
        val ctx = context ?: return
        DebugLog.i(ctx, "Settings", "open template editor id=$templateId")
        val intent = Intent(ctx, TemplateEditActivity::class.java).apply {
            putExtra(TemplateEditActivity.EXTRA_TEMPLATE_ID, templateId)
        }
        startActivity(intent)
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
        layoutLogEntry?.visibility = if (AppPrefs.isLogEntryUnlocked(ctx)) View.VISIBLE else View.GONE
    }

    private fun refreshTemplateList() {
        val ctx = context ?: return
        val container = templateListContainer ?: return
        container.removeAllViews()
        val inflater = LayoutInflater.from(ctx)

        if (templates.isEmpty()) {
            val emptyView = TextView(ctx).apply {
                text = "暂无计费模板，请点击下方“新建模板”创建"
                textSize = 14f
                setPadding(0, dp(16), 0, dp(16))
                setTextColor(
                    com.google.android.material.color.MaterialColors.getColor(
                        ctx,
                        com.google.android.material.R.attr.colorOnSurfaceVariant,
                        0xFF5E534C.toInt()
                    )
                )
            }
            container.addView(emptyView)
            return
        }

        for (t in templates) {
            val item = inflater.inflate(R.layout.item_template, container, false)
            item.findViewById<TextView>(R.id.tvTemplateItemName).text = t.name

            val nightLine = if (t.nightEnabled) {
                "夜间（${t.nightRangeText()}）起步 ¥${formatNum(t.nightStartPrice)} · 里程 ¥${formatNum(t.nightKmPrice)}/km"
            } else {
                "夜间差异化计费：未启用"
            }
            item.findViewById<TextView>(R.id.tvTemplateItemSummary).text =
                "白天：起步 ¥${formatNum(t.dayStartPrice)} 含 ${formatNum(t.startKm)} km · 里程 ¥${formatNum(t.dayKmPrice)}/km\n$nightLine"

            val badge = item.findViewById<TextView>(R.id.tvTemplateItemBadge)
            badge.visibility = if (t.id == template.id) View.VISIBLE else View.GONE

            item.setOnClickListener {
                if (t.id != template.id) {
                    TemplateStore.select(ctx, t.id)
                    reloadData()
                    Toast.makeText(ctx, "已切换到「${t.name}」", Toast.LENGTH_SHORT).show()
                    DebugLog.i(ctx, "Settings", "switch template to id=${t.id}, name=${t.name}")
                }
            }

            item.findViewById<View>(R.id.btnEditTemplateItem).setOnClickListener {
                openTemplateEditor(t.id)
            }

            container.addView(item)
        }
    }

    private fun confirmDeleteCurrentTemplate() {
        val ctx = context ?: return
        val all = TemplateStore.list(ctx)
        if (all.isEmpty()) {
            Toast.makeText(ctx, "暂无模板可删除", Toast.LENGTH_SHORT).show()
            return
        }
        val current = TemplateStore.load(ctx)
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("删除模板")
            .setMessage("确定删除当前模板「${current.name}」吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                if (TemplateStore.delete(ctx, current.id)) {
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
        templateListContainer = null
        layoutLogEntry = null
        switchDebugLog = null
        super.onDestroyView()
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