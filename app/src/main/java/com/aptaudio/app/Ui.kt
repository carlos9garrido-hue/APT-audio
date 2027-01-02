package com.aptaudio.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

val PURPLE = Color.parseColor("#341539")
val CARD = Color.parseColor("#45224B")
val GREY = Color.parseColor("#BEB6C2")
val WHITE = Color.WHITE

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radius: Int = 16) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.label(value: String, size: Float, color: Int = WHITE) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
}

fun Context.card() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(CARD)
    setPadding(dp(16), dp(12), dp(16), dp(12))
}

fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER
}

/** Botón redondo con icono. */
fun Context.circle(icon: Int, color: Int, description: String, padding: Int) =
    ImageButton(this).apply {
        setImageResource(icon)
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        contentDescription = description
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x55888888), shape, null)
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
    }

fun SeekBar.paint() {
    progressTintList = ColorStateList.valueOf(WHITE)
    thumbTintList = ColorStateList.valueOf(WHITE)
    progressBackgroundTintList = ColorStateList.valueOf(GREY)
}

fun SeekBar.onChange(change: (Int, Boolean) -> Unit) =
    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) =
            change(value, fromUser)
        override fun onStartTrackingTouch(bar: SeekBar) {}
        override fun onStopTrackingTouch(bar: SeekBar) {}
    })

fun time(ms: Int): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
