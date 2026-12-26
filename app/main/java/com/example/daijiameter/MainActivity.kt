package com.example.daijiameter

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment

class MainActivity : AppCompatActivity() {

    private var currentPage: MainPage = MainPage.HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val restoredFragment = if (savedInstanceState != null) {
            supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        } else {
            null
        }
        val initialPage = if (savedInstanceState == null) {
            parsePage(intent)
        } else {
            pageFromName(savedInstanceState.getString(KEY_CURRENT_PAGE))
                ?: pageFromFragment(restoredFragment)
        }
        currentPage = initialPage

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragmentContainer, createFragment(initialPage))
                .commitNow()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentPage != MainPage.HOME) {
                    openHome()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CURRENT_PAGE, currentPage.name)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showPage(parsePage(intent))
    }

    override fun onDestroy() {
        // 正常退出时立即锁定日志入口；进程被回收时内存状态也会自动丢失。
        if (isFinishing && !isChangingConfigurations) {
            AppPrefs.setLogEntryUnlocked(applicationContext, false)
        }
        super.onDestroy()
    }

    fun openHome() {
        showPage(MainPage.HOME)
    }

    fun openHistory() {
        showPage(MainPage.HISTORY)
    }

    fun openSettings() {
        showPage(MainPage.SETTINGS)
    }

    private fun showPage(page: MainPage) {
        if (page == currentPage) return
        currentPage = page
        val transaction = supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragmentContainer, createFragment(page))
        if (supportFragmentManager.isStateSaved) {
            transaction.commitAllowingStateLoss()
        } else {
            transaction.commitNow()
        }
    }

    private fun parsePage(intent: Intent?): MainPage {
        return when (intent?.getStringExtra("tab")) {
            "history" -> MainPage.HISTORY
            "settings" -> MainPage.SETTINGS
            else -> MainPage.HOME
        }
    }

    private fun pageFromName(name: String?): MainPage? {
        return when (name) {
            MainPage.HOME.name -> MainPage.HOME
            MainPage.HISTORY.name -> MainPage.HISTORY
            MainPage.SETTINGS.name -> MainPage.SETTINGS
            else -> null
        }
    }

    private fun pageFromFragment(fragment: Fragment?): MainPage {
        return when (fragment) {
            is HistoryFragment -> MainPage.HISTORY
            is SettingsFragment -> MainPage.SETTINGS
            else -> MainPage.HOME
        }
    }

    private fun createFragment(page: MainPage): Fragment {
        return when (page) {
            MainPage.HOME -> HomeFragment()
            MainPage.HISTORY -> HistoryFragment()
            MainPage.SETTINGS -> SettingsFragment()
        }
    }

    private enum class MainPage {
        HOME,
        HISTORY,
        SETTINGS
    }

    companion object {
        private const val KEY_CURRENT_PAGE = "current_page"
    }
}
