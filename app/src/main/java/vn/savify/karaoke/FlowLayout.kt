package vn.savify.karaoke

import android.content.Context
import android.view.View
import android.view.ViewGroup

/**
 * Xep cac view con tu trai sang phai; het cho trong 1 hang thi tu xuong hang tiep theo (hang 2, hang 3...).
 * Dung cho cac chip chu de (Goi y cho ban, Nhac, Phim, ... Kham pha) de khong bi an ngoai man hinh.
 * Margin cua tung view con (LinearLayout.LayoutParams / MarginLayoutParams) duoc ton trong.
 */
class FlowLayout(ctx: Context) : ViewGroup(ctx) {

    override fun checkLayoutParams(p: LayoutParams?): Boolean = p is MarginLayoutParams

    override fun generateDefaultLayoutParams(): LayoutParams = MarginLayoutParams(-2, -2)

    override fun generateLayoutParams(p: LayoutParams?): LayoutParams =
        if (p is MarginLayoutParams) MarginLayoutParams(p) else MarginLayoutParams(p ?: MarginLayoutParams(-2, -2))

    override fun generateLayoutParams(attrs: android.util.AttributeSet?): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wMode = MeasureSpec.getMode(widthMeasureSpec)
        val wSize = MeasureSpec.getSize(widthMeasureSpec)
        val maxW = if (wMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else wSize - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineH = 0
        var usedW = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            val lp = c.layoutParams as MarginLayoutParams
            c.measure(
                getChildMeasureSpec(widthMeasureSpec, paddingLeft + paddingRight + lp.leftMargin + lp.rightMargin, lp.width),
                getChildMeasureSpec(heightMeasureSpec, paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin, lp.height)
            )
            val cw = c.measuredWidth + lp.leftMargin + lp.rightMargin
            val ch = c.measuredHeight + lp.topMargin + lp.bottomMargin
            // het cho (khong tinh le phai cua view cuoi hang) -> xuong hang
            if (x > 0 && x + cw - lp.rightMargin > maxW) {
                y += lineH
                x = 0
                lineH = 0
            }
            x += cw
            if (x > usedW) usedW = x
            if (ch > lineH) lineH = ch
        }
        val totalH = y + lineH + paddingTop + paddingBottom
        setMeasuredDimension(
            resolveSize(usedW + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize(totalH, heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = (r - l) - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            val lp = c.layoutParams as MarginLayoutParams
            val cw = c.measuredWidth + lp.leftMargin + lp.rightMargin
            val ch = c.measuredHeight + lp.topMargin + lp.bottomMargin
            if (x > 0 && x + cw - lp.rightMargin > maxW) {
                y += lineH
                x = 0
                lineH = 0
            }
            val left = paddingLeft + x + lp.leftMargin
            val top = paddingTop + y + lp.topMargin
            c.layout(left, top, left + c.measuredWidth, top + c.measuredHeight)
            x += cw
            if (ch > lineH) lineH = ch
        }
    }
}
