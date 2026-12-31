package com.wanderwildwood.ibasho.ui.settings

import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.activity.OnBackPressedCallback
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.material.appbar.MaterialToolbar
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.ui.FmdActivity

/**
 * The pages behind a screen's rows, kept in the one activity: one column shows at a time, the
 * title names it, and Back (the arrow or the phone's own) returns to the first. Which page is
 * open is saved, so it survives rotation and the process being ended.
 */
class SubPages(
    private val activity: FmdActivity,
    @StringRes private val mainTitle: Int,
) {
    private class Page(@IdRes val id: Int, @StringRes val title: Int)

    private val pages = mutableListOf<Page>()
    private var current = R.id.pageMain

    /** Called each time the first page comes back, to redraw what its rows say. */
    var onMain: Runnable? = null

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = show(R.id.pageMain)
    }

    init {
        activity.onBackPressedDispatcher.addCallback(activity, back)
    }

    /** [row] on the first page opens [page]. */
    fun add(@IdRes row: Int, @IdRes page: Int, @StringRes title: Int) {
        pages.add(Page(page, title))
        activity.findViewById<View>(row).setOnClickListener { show(page) }
        asButtons(row)
    }

    /** A pressable row is announced as a button. */
    fun asButtons(@IdRes vararg rows: Int) {
        for (row in rows) {
            ViewCompat.setAccessibilityDelegate(
                activity.findViewById(row),
                object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfoCompat,
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = Button::class.java.name
                    }
                },
            )
        }
    }

    fun isOpen(@IdRes page: Int): Boolean = current == page

    fun show(@IdRes page: Int) {
        val changed = page != current
        current = page
        activity.findViewById<View>(R.id.pageMain).visibility =
            if (page == R.id.pageMain) View.VISIBLE else View.GONE
        for (p in pages) {
            activity.findViewById<View>(p.id).visibility = if (p.id == page) View.VISIBLE else View.GONE
        }
        val title = activity.getString(pages.firstOrNull { it.id == page }?.title ?: mainTitle)
        activity.title = title
        activity.findViewById<MaterialToolbar>(R.id.toolbar).title = title
        back.isEnabled = page != R.id.pageMain
        if (changed) {
            val scroll = activity.findViewById<View>(R.id.scrollView)
            WindowCompat.getInsetsController(activity.window, scroll).hide(WindowInsetsCompat.Type.ime())
            activity.currentFocus?.clearFocus()
            scroll.scrollTo(0, 0)
            ViewCompat.setAccessibilityPaneTitle(scroll, title)
        }
        if (page == R.id.pageMain) onMain?.run()
    }

    /** The toolbar's arrow; call after FmdActivity.onResume, which sets its own. */
    fun takeArrow() {
        activity.findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener {
            if (current == R.id.pageMain) activity.finish() else show(R.id.pageMain)
        }
    }

    fun save(state: Bundle) {
        // By position: resource numbers may differ after an update.
        state.putInt(KEY, pages.indexOfFirst { it.id == current })
    }

    fun restore(state: Bundle?) {
        val index = state?.getInt(KEY, -1) ?: -1
        show(pages.getOrNull(index)?.id ?: R.id.pageMain)
    }

    private companion object {
        const val KEY = "sub_page"
    }
}
