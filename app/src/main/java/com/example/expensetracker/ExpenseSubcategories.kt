package com.example.expensetracker

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.PathParser

internal data class SubcategoryItem(
    val name: String,
    val pathData: String
)

internal object ExpenseSubcategories {
    private const val VIEWPORT = 24f

    private val byCategory: Map<String, List<SubcategoryItem>> = mapOf(
        "Food" to listOf(
            SubcategoryItem("Vegetables", "M4,20L11,8.5A3.5,3.5 0 0,1 15.5,13ZM13.5,10.5L16.5,3.5M13.5,10.5L20.5,7.5M13.5,10.5L19,4.5M10,12.5L11.5,14M7.5,15L9,16.5"),
            SubcategoryItem("Dining", "M7,3V11M5,3V8A2,2 0 0,0 9,8V3M7,11V21M16,3C14,5 14,9 14,12H17V21"),
            SubcategoryItem("Milk", "M8,3H16V6L18,9V20A1,1 0 0,1 17,21H7A1,1 0 0,1 6,20V9L8,6ZM8,6H16M6,9H18M10,14A2,2 0 0,0 14,14C14,12.5 12,11 12,11C12,11 10,12.5 10,14Z"),
            SubcategoryItem("Eggs", "M12,3C8.5,3 5.5,9 5.5,14A6.5,6.5 0 0,0 18.5,14C18.5,9 15.5,3 12,3Z"),
            SubcategoryItem("Snacks", "M12,4L20,19H4ZM10,13H10.01M14,14H14.01M12,17H12.01")
        ),
        "Transport" to listOf(
            SubcategoryItem("Fuel", "M5,21V5A2,2 0 0,1 7,3H13A2,2 0 0,1 15,5V21M4,21H16M7,7H13V11H7ZM15,8H17L19,10V16A1.5,1.5 0 0,1 16,16"),
            SubcategoryItem("Cab", "M5,14L7,8H17L19,14V18H17V16H7V18H5ZM7.5,13H9.5M14.5,13H16.5M9,8L10,5H14L15,8"),
            SubcategoryItem("Transit", "M6,4H18A2,2 0 0,1 20,6V15A2,2 0 0,1 18,17H6A2,2 0 0,1 4,15V6A2,2 0 0,1 6,4ZM4,11H20M8,17L6,21M16,17L18,21"),
            SubcategoryItem("Flight", "M2,13L9,11L14,3H16L13,11L20,11L22,9H23L22,12L23,15H22L20,13L13,13L16,21H14L9,13L2,11Z"),
            SubcategoryItem("Parking", "M5,4H19A1,1 0 0,1 20,5V19A1,1 0 0,1 19,20H5A1,1 0 0,1 4,19V5A1,1 0 0,1 5,4ZM9,16V8H13A2.5,2.5 0 0,1 13,13H9")
        ),
        "Shopping" to listOf(
            SubcategoryItem("Clothing", "M9,4L12,6L15,4L20,7L18,11L16,10V20H8V10L6,11L4,7Z"),
            SubcategoryItem("Electronics", "M4,6H20V16H4ZM2,19H22"),
            SubcategoryItem("Home", "M3,11L12,3L21,11M6,10V20H18V10M10,20V14H14V20"),
            SubcategoryItem("Gifts", "M4,10H20V20H4ZM3,7H21V10H3ZM12,7V20M12,7C10,7 8,6 8,4.5C8,3.5 9,3 10,3.5C11,4 12,7 12,7ZM12,7C14,7 16,6 16,4.5C16,3.5 15,3 14,3.5C13,4 12,7 12,7Z"),
            SubcategoryItem("Groceries", "M6,6H21L19.5,14H7.5ZM6,6L5,3H2M9,19A1,1 0 1,1 9,19.01M18,19A1,1 0 1,1 18,19.01")
        ),
        "Bills" to listOf(
            SubcategoryItem("Mobile", "M8,3H16A1,1 0 0,1 17,4V20A1,1 0 0,1 16,21H8A1,1 0 0,1 7,20V4A1,1 0 0,1 8,3ZM11,18H13"),
            SubcategoryItem("Card", "M3,6H21V18H3ZM3,10H21M7,14H10"),
            SubcategoryItem("Insurance", "M12,3L5,6V11.5C5,16 8,19.5 12,21C16,19.5 19,16 19,11.5V6ZM9,12L11,14L15,10"),
            SubcategoryItem("Streaming", "M4,5H20V16H4ZM9,20H15M10,8.5L15,10.5L10,12.5Z"),
            SubcategoryItem("EMI", "M4,9L12,4L20,9ZM5,11V17M9,11V17M15,11V17M19,11V17M3,19H21")
        ),
        "Health" to listOf(
            SubcategoryItem("Doctor", "M6,4V9A4,4 0 0,0 14,9V4M10,13V17A3,3 0 0,0 16,17V15M16,15A2,2 0 1,1 16,14.99"),
            SubcategoryItem("Medicine", "M8,16L16,8A3.5,3.5 0 0,0 11,3L3,11A3.5,3.5 0 0,0 8,16ZM9.5,9.5L14.5,14.5"),
            SubcategoryItem("Fitness", "M3,10V14M6,7V17M18,7V17M21,10V14M6,12H18"),
            SubcategoryItem("Checkup", "M12,20C12,20 4,14.5 4,9A4.5,4.5 0 0,1 12,6.5A4.5,4.5 0 0,1 20,9C20,14.5 12,20 12,20ZM8,11H10L11.5,8.5L13,13.5L14.5,11H16"),
            SubcategoryItem("Dental", "M8,4C6,4 5,6 5,8C5,11 6.5,14 7.5,19C8,20.5 9.5,20.5 10,19L11,15H13L14,19C14.5,20.5 16,20.5 16.5,19C17.5,14 19,11 19,8C19,6 18,4 16,4C14,4 13,5 12,5C11,5 10,4 8,4Z")
        ),
        "Entertainment" to listOf(
            SubcategoryItem("Movies", "M3,6H21V18H3ZM7,6V18M17,6V18M3,10H7M3,14H7M17,10H21M17,14H21"),
            SubcategoryItem("Games", "M6,8H18A3,3 0 0,1 21,11V14A3,3 0 0,1 18,17H16L14,14H10L8,17H6A3,3 0 0,1 3,14V11A3,3 0 0,1 6,8ZM8,11V13M7,12H9M15,11.5H15.01M17,13H17.01"),
            SubcategoryItem("Music", "M9,18V6L19,4V16M9,18A2,2 0 1,1 5,18A2,2 0 0,1 9,18ZM19,16A2,2 0 1,1 15,16A2,2 0 0,1 19,16Z"),
            SubcategoryItem("Events", "M3,9A2,2 0 0,0 3,15V18H21V15A2,2 0 0,0 21,9V6H3ZM14,6V18"),
            SubcategoryItem("Travel", "M12,3A6,6 0 0,1 18,9C18,14 12,21 12,21C12,21 6,14 6,9A6,6 0 0,1 12,3ZM12,9A2,2 0 1,1 12,9.01")
        ),
        "Home Utilities" to listOf(
            SubcategoryItem("Rent", "M3,11L12,3L21,11M6,10V20H18V10M11,15A2,2 0 1,1 11,15.01M13,15H16"),
            SubcategoryItem("Electric", "M13,2L4,14H11L10,22L20,10H13Z"),
            SubcategoryItem("Water", "M12,3C9,7 6,10.5 6,14A6,6 0 0,0 18,14C18,10.5 15,7 12,3Z"),
            SubcategoryItem("Gas", "M12,3C14,6 17,9 17,13.5A5,5 0 0,1 7,13.5C7,10.5 9,8.5 10,7C10,9 11,10 12,10C12,8 12,5.5 12,3Z"),
            SubcategoryItem("Internet", "M2,9C7,4 17,4 22,9M5.5,12.5C9,9 15,9 18.5,12.5M9,16C10.5,14.5 13.5,14.5 15,16M12,19H12.01")
        ),
        "Other" to listOf(
            SubcategoryItem("Education", "M2,9L12,4L22,9L12,14ZM6,11V16C6,17.5 8.5,19 12,19C15.5,19 18,17.5 18,16V11"),
            SubcategoryItem("Donation", "M12,20C12,20 4,14.5 4,9A4.5,4.5 0 0,1 12,6.5A4.5,4.5 0 0,1 20,9C20,14.5 12,20 12,20Z"),
            SubcategoryItem("Fees", "M6,3H18V21L15,19L12,21L9,19L6,21ZM9,8H15M9,12H15M9,16H12"),
            SubcategoryItem("Repair", "M14,4A4,4 0 0,0 9,9L4,14L10,20L15,15A4,4 0 0,0 20,10L17,13L11,7Z"),
            SubcategoryItem("Misc", "M12,4L14.5,9.5L20,12L14.5,14.5L12,20L9.5,14.5L4,12L9.5,9.5Z")
        )
    )

    fun itemsFor(category: String): List<SubcategoryItem> = byCategory[category].orEmpty()

    fun findItem(category: String, subcategory: String?): SubcategoryItem? {
        if (subcategory.isNullOrBlank()) return null
        return byCategory[category]?.firstOrNull { it.name.equals(subcategory, ignoreCase = true) }
    }

    fun iconDrawable(pathData: String, color: Int): Drawable {
        val basePath = runCatching { PathParser.createPathFromPathData(pathData) }.getOrNull() ?: Path()
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.color = color
            }
            private val scaledPath = Path()
            private val matrix = Matrix()

            override fun draw(canvas: Canvas) {
                val bounds = bounds
                if (bounds.isEmpty) return
                val scale = minOf(bounds.width(), bounds.height()) / VIEWPORT
                matrix.reset()
                matrix.setScale(scale, scale)
                matrix.postTranslate(
                    bounds.left + (bounds.width() - VIEWPORT * scale) / 2f,
                    bounds.top + (bounds.height() - VIEWPORT * scale) / 2f
                )
                basePath.transform(matrix, scaledPath)
                paint.strokeWidth = 1.85f * scale
                canvas.drawPath(scaledPath, paint)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    fun buildIconChipGrid(
        activity: Activity,
        category: String,
        selectedSubcategory: String?,
        onSelect: (String?) -> Unit
    ): ViewGroup {
        val green = Color.rgb(40, 92, 73)
        val greenBg = Color.rgb(227, 241, 234)
        val ink = Color.rgb(32, 47, 43)
        val muted = Color.rgb(111, 126, 120)
        val line = Color.rgb(229, 235, 231)
        val cardBg = Color.rgb(247, 249, 247)

        val items = itemsFor(category)
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        items.forEachIndexed { index, item ->
            val isSelected = item.name.equals(selectedSubcategory, ignoreCase = true)
            val chip = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(activity, 2), dp(activity, 9), dp(activity, 2), dp(activity, 8))
                background = GradientDrawable().apply {
                    setColor(if (isSelected) greenBg else cardBg)
                    cornerRadius = dp(activity, 13).toFloat()
                    setStroke(dp(activity, if (isSelected) 2 else 1), if (isSelected) green else line)
                }
                isClickable = true
                isFocusable = true
                contentDescription = item.name
                setOnClickListener {
                    onSelect(if (isSelected) null else item.name)
                }
            }
            chip.addView(
                ImageView(activity).apply {
                    setImageDrawable(iconDrawable(item.pathData, if (isSelected) green else ink))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20))
            )
            chip.addView(
                TextView(activity).apply {
                    text = item.name
                    textSize = 9.5f
                    setTextColor(if (isSelected) green else muted)
                    if (isSelected) setTypeface(typeface, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(activity, 4), 0, 0)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            row.addView(
                chip,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) marginStart = dp(activity, 3)
                    if (index < items.lastIndex) marginEnd = dp(activity, 3)
                }
            )
        }
        return row
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
