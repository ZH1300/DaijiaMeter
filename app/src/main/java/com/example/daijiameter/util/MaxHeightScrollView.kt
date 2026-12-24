package com.example.daijiameter.util

import android.content.Context
import android.util.AttributeSet
import androidx.core.widget.NestedScrollView
import com.example.daijiameter.R

class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : NestedScrollView(context, attrs, defStyleAttr) {

    var maxHeightRatio: Float = 0.82f

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.MaxHeightScrollView)
            try {
                maxHeightRatio = a.getFloat(R.styleable.MaxHeightScrollView_maxHeightRatio, 0.82f)
            } finally {
                a.recycle()
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val screenHeight = resources.displayMetrics.heightPixels
        val maxHeight = (screenHeight * maxHeightRatio).toInt()
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val limitedHeight = when (heightMode) {
            MeasureSpec.EXACTLY -> minOf(heightSize, maxHeight)
            MeasureSpec.AT_MOST -> minOf(heightSize, maxHeight)
            else -> maxHeight
        }
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(limitedHeight, MeasureSpec.AT_MOST)
        )
    }
}