package com.wanderwildwood.ibasho.ui.paging

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs

/**
 * A screen that turns pages instead of scrolling.
 *
 * Taken from kotozute, where it was written for the same panel and for the same reason MMD's
 * own lists page: a screen that redraws in full renders inertia as a smear, and spends the
 * battery drawing it. These screens are a `ScrollView` holding one long column of rows, so
 * there is no adapter to ask how tall anything is. Instead: intercept the drag before the
 * ScrollView starts scrolling with it, move exactly one screen, and swallow whatever is left
 * of the gesture. One swipe is one page however far the finger keeps going.
 *
 * Taps are untouched. A drag is only claimed once it passes the touch slop *and* is plainly
 * more vertical than horizontal, so a row's own click still fires.
 *
 * Pages end on whole rows, as settings screens and dialogs do (STYLE.md): the row the foot of
 * the page cuts through is neither drawn nor pressable until the next page, which opens on it.
 */
class PagingScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private var downX = 0f
    private var downY = 0f
    private var turned = false

    /**
     * Blank space past the end of the column, so the last page can begin on a row edge.
     *
     * Without it the last page is the one place a page cannot land on a row edge: the scroll
     * stops where the content runs out, which can leave a row cut through the middle under the
     * toolbar. It must be at least the tallest row, and well short of a page.
     *
     * Two differences from kotozute's. It sits on the column rather than on this view's own
     * padding, because every screen here hands this view to the edge-to-edge helper, which
     * sets the bottom padding to the system bar's height and would wipe the slack out. And it
     * is only added where this view fills the screen: a dialog sizes itself to what it holds,
     * and slack there would simply be a dialog 144dp too tall.
     */
    private var slack = 0

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (slack == 0 && layoutParams?.height == ViewGroup.LayoutParams.MATCH_PARENT) {
            val column = getChildAt(0) ?: return
            slack = (SLACK_DP * resources.displayMetrics.density).toInt()
            column.setPadding(
                column.paddingLeft, column.paddingTop, column.paddingRight,
                column.paddingBottom + slack
            )
        }
    }

    /** Letting go stops the page rather than throwing the column across several screens. */
    override fun fling(velocityY: Int) = Unit

    /**
     * The gesture, wherever it arrives: over a row it reaches [onInterceptTouchEvent], over a
     * gap between rows it goes straight to [onTouchEvent]. Both have to turn the page, or a
     * swipe over a row pages and a swipe two pixels lower scrolls.
     *
     * @return true once the page has turned and the rest of the drag should be swallowed.
     */
    private fun track(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                turned = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (turned) return true
                val dy = ev.y - downY
                val dx = ev.x - downX
                if (abs(dy) > slop && abs(dy) > abs(dx)) {
                    turned = true
                    turnPage(forward = dy < 0)
                    return true
                }
            }
        }
        return turned
    }

    /**
     * The top of the row the page's foot cuts through, in the column's coordinates, as last
     * drawn; null when the page ends on a whole row. See [PageTurn.footCut].
     */
    private var footCut: Int? = null

    private fun footCutNow(): Int? {
        val page = height - paddingTop - paddingBottom
        if (page <= 0) return null
        val (container, offset) = rowContainer() ?: return null
        val top = scrollY + paddingTop
        return PageTurn.footCut(top, top + page, rowsOf(container, offset, page))
    }

    /** Draws the column only down to the cut row, so the page's foot shows blank, not half a row. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val cut = footCutNow()
        footCut = cut
        if (cut == null) return super.drawChild(canvas, child, drawingTime)
        // The canvas is in the column's coordinates here (this view's scroll already applied).
        val saved = canvas.save()
        canvas.clipRect(scrollX, scrollY, scrollX + width, cut)
        val more = super.drawChild(canvas, child, drawingTime)
        canvas.restoreToCount(saved)
        return more
    }

    // Never intercepts the DOWN over a row that shows, so the row still gets its tap. Over the
    // blank foot, where the cut row is hidden, a press reaches nothing; a swipe still turns.
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val cut = footCut
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && cut != null && ev.y + scrollY >= cut) {
            track(ev)
            return true
        }
        return track(ev)
    }

    // Never passed to super: the base class is what scrolls continuously.
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return true
    }

    /** One screen on, or one back, landing on a row's edge. */
    private fun turnPage(forward: Boolean) {
        val page = height - paddingTop - paddingBottom
        val column = getChildAt(0) ?: return
        val (container, offset) = rowContainer() ?: return

        val rows = rowsOf(container, offset, page)

        val target = PageTurn.target(
            current = scrollY,
            page = page,
            maxScroll = (column.height - page).coerceAtLeast(0),
            contentHeight = column.height - slack,
            rows = rows,
            forward = forward
        ) ?: return

        scrollTo(0, target)
    }

    /**
     * The visible children of [group] as rows, at [offset]. A child taller than a [page] that
     * is itself a vertical column of rows (Setup warnings' permission list, one layout holding
     * every permission) is taken row by row instead: as one row it could only be cut through
     * the middle, and a page landed mid-line under the toolbar (hunt 12-05).
     */
    private fun rowsOf(group: ViewGroup, offset: Int, page: Int): List<PageTurn.Row> =
        (0 until group.childCount)
            .map { group.getChildAt(it) }
            .filter { it.visibility != GONE }
            .flatMap { child ->
                val inner = child as? LinearLayout
                if (child.height > page && inner != null && inner.orientation == LinearLayout.VERTICAL &&
                    (0 until inner.childCount).count { inner.getChildAt(it).visibility != GONE } > 1
                ) {
                    rowsOf(inner, offset + child.top, page)
                } else {
                    listOf(PageTurn.Row(top = offset + child.top, height = child.height))
                }
            }

    /**
     * The view whose children are the rows, and its top in this view's coordinates: descend
     * while there is exactly one visible child that could hold rows, so a screen wrapped in
     * an extra layout still pages by its rows and not by the wrapper.
     */
    private fun rowContainer(): Pair<ViewGroup, Int>? {
        var container = getChildAt(0) as? ViewGroup ?: return null
        var offset = container.top
        while (true) {
            val visible = (0 until container.childCount)
                .map { container.getChildAt(it) }
                .filter { it.visibility != GONE }
            val only = visible.singleOrNull() as? ViewGroup ?: return container to offset
            if (only.childCount == 0) return container to offset
            offset += only.top
            container = only
        }
    }

    private companion object {
        /** See [slack]: must clear the tallest row, and stay well short of a page. */
        const val SLACK_DP = 144f
    }
}
