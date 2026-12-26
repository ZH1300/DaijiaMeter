package com.example.daijiameter

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.example.daijiameter.data.TemplateStore
import com.example.daijiameter.util.DebugLog
import com.example.daijiameter.util.UpdateChecker
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    private lateinit var bottomNav: BottomNavigationView
    private var currentTabId: Int = R.id.nav_home

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottomNav)
        applyFoldableBottomNavWidth()

        val restoredTab = savedInstanceState?.getInt(KEY_CURRENT_TAB, R.id.nav_home)
            ?: R.id.nav_home
        val initialTab = if (savedInstanceState == null) parseTabExtra(intent) else restoredTab

        currentTabId = initialTab
        bottomNav.selectedItemId = initialTab

        if (savedInstanceState == null) {
            val initialFragment = createFragmentForTab(initialTab) ?: HomeFragment()
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragmentContainer, initialFragment)
                .commitNow()
        }

        bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == currentTabId) {
                return@setOnItemSelectedListener true
            }
            val target = createFragmentForTab(item.itemId)
            if (target == null) {
                return@setOnItemSelectedListener false
            }
            switchFragment(target, item.itemId)
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentTabId != R.id.nav_home) {
                    bottomNav.selectedItemId = R.id.nav_home
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (savedInstanceState == null && TemplateStore.list(this).isEmpty()) {
            DebugLog.i(this, "MainActivity", "no templates, guide to create template")
            startActivity(
                Intent(this, TemplateEditActivity::class.java)
                    .putExtra(TemplateEditActivity.EXTRA_NEW_TEMPLATE, true)
            )
        }

        UpdateChecker.check(this) { info ->
            if (info != null && !isFinishing && !isDestroyed) {
                showUpdateDialog(info)
            }
        }
    }

    private fun showUpdateDialog(info: UpdateChecker.UpdateInfo) {
        DebugLog.i(
            this,
            "MainActivity",
            "show update dialog new=${info.versionName}, code=${info.versionCode}"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("发现新版本 v${info.versionName}")
            .setMessage(info.notes.ifBlank { "建议更新到最新版本" })
            .setNegativeButton("稍后", null)
            .setPositiveButton("前往下载") { _, _ ->
                val url = info.downloadUrl.ifBlank {
                    "https://github.com/ZH1300/DaijiaMeter/releases/latest"
                }
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: Exception) {
                    DebugLog.e(this, "MainActivity", "open download url failed", e)
                }
            }
            .show()
    }

    private fun applyFoldableBottomNavWidth() {
        if (resources.configuration.screenWidthDp < 600) return
        val lp = bottomNav.layoutParams
        if (lp is LinearLayout.LayoutParams) {
            lp.width = (480 * resources.displayMetrics.density).toInt()
            lp.gravity = Gravity.CENTER_HORIZONTAL
            bottomNav.layoutParams = lp
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CURRENT_TAB, currentTabId)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        selectTab(parseTabExtra(intent))
    }

    fun selectTab(itemId: Int) {
        if (itemId == currentTabId) return
        bottomNav.selectedItemId = itemId
    }

    private fun parseTabExtra(intent: Intent?): Int {
        return when (intent?.getStringExtra("tab")) {
            "history" -> R.id.nav_history
            "settings" -> R.id.nav_settings
            else -> R.id.nav_home
        }
    }

    private fun createFragmentForTab(itemId: Int): Fragment? {
        return when (itemId) {
            R.id.nav_home -> HomeFragment()
            R.id.nav_history -> HistoryFragment()
            R.id.nav_settings -> SettingsFragment()
            else -> null
        }
    }

    private fun switchFragment(fragment: Fragment, tabId: Int) {
        currentTabId = tabId
        val transaction = supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragmentContainer, fragment)

        if (supportFragmentManager.isStateSaved) {
            transaction.commitAllowingStateLoss()
        } else {
            transaction.commitNow()
        }
    }

    companion object {
        private const val KEY_CURRENT_TAB = "current_tab_id"
    }
}