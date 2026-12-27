package com.laoliu.tingshu

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** 界面配色与小工具（不依赖第三方库）。 */
object C {
    val green = Color.parseColor("#2E7D32")
    val greenLight = Color.parseColor("#E8F5E9")
    val paper = Color.parseColor("#F5F1E8")
    val readerPaper = Color.parseColor("#F6EFD9")
    val ink = Color.parseColor("#2B2B2B")
    val inkSoft = Color.parseColor("#7A7468")
    val card = Color.WHITE
    val highlight = Color.parseColor("#FFE08A")
    val covers = intArrayOf(
        Color.parseColor("#8D6E63"), Color.parseColor("#5C6BC0"), Color.parseColor("#26A69A"),
        Color.parseColor("#EF6C00"), Color.parseColor("#AD1457"), Color.parseColor("#558B2F")
    )
}

fun Context.dp(v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

fun Context.rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

/** 带按压水波纹的圆角背景。 */
fun Context.pressable(color: Int, radiusDp: Int, strokeColor: Int? = null) =
    RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22000000")),
        rounded(color, radiusDp, strokeColor), rounded(Color.WHITE, radiusDp))

fun Context.vbox(padDp: Int = 16): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
}

fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

/** 主按钮：绿色实心圆角。 */
fun Context.primaryButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
    this.text = text
    textSize = 16f
    setTextColor(Color.WHITE)
    typeface = Typeface.DEFAULT_BOLD
    gravity = Gravity.CENTER
    setPadding(dp(14), dp(12), dp(14), dp(12))
    background = pressable(C.green, 24)
    isClickable = true
    setOnClickListener { onClick() }
}

/** 次按钮：白底绿字描边。 */
fun Context.ghostButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
    this.text = text
    textSize = 15f
    setTextColor(C.green)
    gravity = Gravity.CENTER
    setPadding(dp(12), dp(10), dp(12), dp(10))
    background = pressable(Color.WHITE, 22, Color.parseColor("#C8E6C9"))
    isClickable = true
    setOnClickListener { onClick() }
}

fun Context.label(text: String, size: Float = 15f, color: Int = C.ink, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.25f)
    }

fun weighted(marginDp: Int = 0, ctx: Context? = null): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        if (ctx != null) { leftMargin = ctx.dp(marginDp); rightMargin = ctx.dp(marginDp) }
    }

fun fill(): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)

fun Context.margins(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }

fun View.gone(hide: Boolean) { visibility = if (hide) View.GONE else View.VISIBLE }
