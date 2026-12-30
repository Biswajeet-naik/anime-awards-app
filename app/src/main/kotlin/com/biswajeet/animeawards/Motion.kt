package com.biswajeet.animeawards

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import java.util.WeakHashMap

object Motion {

    private val snapOut = DecelerateInterpolator(1.8f)
    private val activeRollers = WeakHashMap<View, ValueAnimator>()

    fun styleDialog(dialog: Dialog) {
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            attributes = attributes?.also { it.windowAnimations = R.style.BrutalistDialogAnim }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun bindPress(view: View, scale: Float = 0.97f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .setDuration(65L)
                        .setInterpolator(snapOut)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(110L)
                        .setInterpolator(snapOut)
                        .start()
                }
            }
            false
        }
    }

    fun flipText(view: TextView, newText: String, direction: Int) {
        view.animate().cancel()
        view.text = newText
        if (direction == 0) {
            view.alpha = 1f
            view.translationX = 0f
            return
        }
        val shift = 20f * view.resources.displayMetrics.density * if (direction > 0) 1f else -1f
        view.alpha = 0f
        view.translationX = shift
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(160L)
            .setInterpolator(snapOut)
            .start()
    }

    fun rollInt(
        view: TextView,
        target: Int,
        animate: Boolean,
        format: (Int) -> String = { it.toString() }
    ) {
        activeRollers.remove(view)?.cancel()
        if (!animate) {
            view.text = format(target)
            return
        }
        val start = view.text?.toString()?.trim()?.toIntOrNull() ?: 0
        if (start == target) {
            view.text = format(target)
            return
        }
        val anim = ValueAnimator.ofInt(start, target).apply {
            duration = 220L
            interpolator = snapOut
            addUpdateListener { va -> view.text = format(va.animatedValue as Int) }
        }
        activeRollers[view] = anim
        anim.start()
    }

    fun crownReveal(view: View) {
        view.animate().cancel()
        val lift = 10f * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = lift
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(snapOut)
            .start()
    }
}
