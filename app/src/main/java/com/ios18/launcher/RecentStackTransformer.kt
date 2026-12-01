package com.ios18.launcher

import android.view.View
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class RecentStackTransformer : ViewPager2.PageTransformer {
    override fun transformPage(page: View, position: Float) {
        page.apply {
            val scaleFactor = 0.88f.coerceAtLeast(1 - abs(position) * 0.12f)
            scaleX = scaleFactor
            scaleY = scaleFactor
            translationX = -position * (width * 0.25f)
            alpha = if (position < -1f || position > 1f) 0f else 1f - abs(position) * 0.35f
            elevation = (10f - abs(position) * 5f)
        }
    }
}
