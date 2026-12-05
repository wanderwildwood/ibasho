package com.wanderwildwood.ibasho.ui.settings

import android.os.Bundle
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeAppBar
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeScrollView

/**
 * Settings behind the cog on the main screen: the same list Finding this phone keeps in its
 * Settings tab, with one more row that opens Finding this phone itself.
 */
class SettingsActivity : FmdActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setupEdgeToEdgeAppBar(findViewById(R.id.appBar))
        setupEdgeToEdgeScrollView(findViewById(R.id.settings_container))
        if (savedInstanceState == null) {
            val list = SettingsFragment()
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, list, list.getStaticTag())
                .commit()
        }
    }
}
