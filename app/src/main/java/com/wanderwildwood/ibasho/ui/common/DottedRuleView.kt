package com.wanderwildwood.ibasho.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * DottedRule.kt for the screens still drawn with views: the thin dotted rule between the rows of
 * an ordinary list (house rule, 3 Nov 2026), 1 dp thick but never more than 1.5 px, 2.3 dp of ink
 * and 1.5 dp of gap. A line-shaped drawable in a 1 dp view drew nothing on the panel, so it is
 * painted here the way the Compose rule paints it. The view's own padding is the inset.
 */
class DottedRuleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF000000.toInt()
        strokeWidth = (1f * dp).coerceAtMost(1.5f)
        pathEffect = DashPathEffect(floatArrayOf(2.3f * dp, 1.5f * dp), 0f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = paddingTop + paddingBottom + kotlin.math.ceil(dp).toInt()
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val y = paddingTop + (height - paddingTop - paddingBottom) / 2f
        canvas.drawLine(paddingLeft.toFloat(), y, (width - paddingRight).toFloat(), y, paint)
    }
}
