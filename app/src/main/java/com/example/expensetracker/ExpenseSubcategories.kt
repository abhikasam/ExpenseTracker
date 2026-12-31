package com.example.expensetracker

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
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
    private const val GRID_COLUMNS = 4

    private val byCategory: Map<String, List<SubcategoryItem>> = mapOf(
        "Food" to listOf(
            SubcategoryItem("Tiffins", "M4,15H20A8,8 0 0,0 4,15ZM2,18H22M12,7V4M10,4H14"),
            SubcategoryItem("Lunch", "M3,12H21A9,9 0 0,1 3,12ZM7,9L7,6M12,9L12,5M17,9L17,6"),
            SubcategoryItem("Curries", "M4,12H20A8,8 0 0,1 4,12ZM2,12H4M20,12H22M8,20H16M8,8.5C8,7 9.5,6.5 9.5,5M12,8.5C12,7 13.5,6.5 13.5,5M16,8.5C16,7 17.5,6.5 17.5,5"),
            SubcategoryItem("Dining", "M7,3V11M5,3V8A2,2 0 0,0 9,8V3M7,11V21M16,3C14,5 14,9 14,12H17V21"),
            SubcategoryItem("Vegetables", "M4,20L11,8.5A3.5,3.5 0 0,1 15.5,13ZM13.5,10.5L16.5,3.5M13.5,10.5L20.5,7.5M13.5,10.5L19,4.5M10,12.5L11.5,14M7.5,15L9,16.5"),
            SubcategoryItem("Eggs", "M12,3C8.5,3 5.5,9 5.5,14A6.5,6.5 0 0,0 18.5,14C18.5,9 15.5,3 12,3Z"),
            SubcategoryItem("Tea & Coffee", "M4,9H16V15A4,4 0 0,1 12,19H8A4,4 0 0,1 4,15ZM16,10H18A2,2 0 0,1 18,14H16M3,21H17M8,6V4M12,6V3"),
            SubcategoryItem("Snacks", "M12,4L20,19H4ZM10,13H10.01M14,14H14.01M12,17H12.01"),
            SubcategoryItem("Bread", "M5,11C3,10 3,6 7,5H17C21,6 21,10 19,11V19H5ZM9,11V15M13,11V15"),
            SubcategoryItem("Fruits", "M12,7C9,6 5,8.5 5,13C5,17.5 8,21 12,20C16,21 19,17.5 19,13C19,8.5 15,6 12,7ZM12,7V4M12,5C14,4 16,4 17,5"),
            SubcategoryItem("Milk & Dairy", "M8,3H16V6L18,9V20A1,1 0 0,1 17,21H7A1,1 0 0,1 6,20V9L8,6ZM8,6H16M6,9H18M10,14A2,2 0 0,0 14,14C14,12.5 12,11 12,11C12,11 10,12.5 10,14Z"),
            SubcategoryItem("Chicken & Meat", "M14,4A5,5 0 0,1 18.5,11.5L13,17A3.5,3.5 0 0,1 8,12L13.5,6.5ZM8.5,16.5L5,20M4.5,18.5A1.5,1.5 0 1,0 4.5,21.5M5,20L6.5,21.5"),
            SubcategoryItem("Fish & Seafood", "M3,12C6,7 12,6 18,12C12,18 6,17 3,12ZM18,12L22,8.5V15.5ZM8,11H8.01"),
            SubcategoryItem("Bakery", "M5,14L7,10H17L19,14V19H5ZM8,10A4,4 0 0,1 16,10M12,6V3M12,14H12.01"),
            SubcategoryItem("Nutrition & Supplements", "M8,4H16V7H8ZM7,7H17V19A2,2 0 0,1 15,21H9A2,2 0 0,1 7,19ZM12,11V17M9,14H15"),
            SubcategoryItem("Street Foods", "M4,11H20L18,20H6ZM7,11C7,7 17,7 17,11M12,7V4M9,15H15"),
            SubcategoryItem("Pizza", "M12,3L20.5,18.5A16,16 0 0,1 3.5,18.5ZM5.3,15.2A14,14 0 0,0 18.7,15.2M11.5,10H11.51M13.5,12.5H13.51M10,13.5H10.01"),
            SubcategoryItem("Burger", "M4,11A8,6 0 0,1 20,11ZM10,8H10.01M14,8H14.01M3,14H21M5,17H19A2,2 0 0,1 17,19H7A2,2 0 0,1 5,17Z"),
            SubcategoryItem("Drinks & Dessert", "M7,3H17L15.5,13H8.5ZM12,13V20M8,20H16M14,3L16,1M9,8H15"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        ),
        "Transport" to listOf(
            SubcategoryItem("Petrol", "M5,21V5A2,2 0 0,1 7,3H13A2,2 0 0,1 15,5V21M4,21H16M7,7H13V11H7ZM15,8H17L19,10V16A1.5,1.5 0 0,1 16,16"),
            SubcategoryItem("Diesel", "M6,21V5A2,2 0 0,1 8,3H14A2,2 0 0,1 16,5V21M4,21H18M9,11A2.5,2.5 0 0,0 13.5,11C13.5,9 11.2,7 11.2,7C11.2,7 9,9 9,11Z"),
            SubcategoryItem("Auto", "M4,15L6,8H15L19,13V17H4ZM7,17A2,2 0 1,0 7,21A2,2 0 0,0 7,17ZM16,17A2,2 0 1,0 16,21A2,2 0 0,0 16,17ZM9,8V13H15"),
            SubcategoryItem("Bike", "M6,17A3,3 0 1,0 6,11A3,3 0 0,0 6,17ZM18,17A3,3 0 1,0 18,11A3,3 0 0,0 18,17ZM6,14L10,8H14L18,14M10,8L12,14H18M14,8L16,6H18"),
            SubcategoryItem("Cab", "M5,14L7,8H17L19,14V18H17V16H7V18H5ZM7.5,13H9.5M14.5,13H16.5M9,8L10,5H14L15,8"),
            SubcategoryItem("Bus", "M6,4H18A2,2 0 0,1 20,6V15A2,2 0 0,1 18,17H6A2,2 0 0,1 4,15V6A2,2 0 0,1 6,4ZM4,11H20M8,17L6,21M16,17L18,21"),
            SubcategoryItem("Metro", "M7,4H17A2,2 0 0,1 19,6V14A2,2 0 0,1 17,16H7A2,2 0 0,1 5,14V6A2,2 0 0,1 7,4ZM5,10H19M9,16L6,21M15,16L18,21M9,13H9.01M15,13H15.01"),
            SubcategoryItem("Train", "M6,4H18A2,2 0 0,1 20,6V15A2,2 0 0,1 18,17H6A2,2 0 0,1 4,15V6A2,2 0 0,1 6,4ZM8,17L6,20M16,17L18,20M4,12H20M9,7H15"),
            SubcategoryItem("Flight", "M2,13L9,11L14,3H16L13,11L20,11L22,9H23L22,12L23,15H22L20,13L13,13L16,21H14L9,13L2,11Z"),
            SubcategoryItem("Parking", "M5,4H19A1,1 0 0,1 20,5V19A1,1 0 0,1 19,20H5A1,1 0 0,1 4,19V5A1,1 0 0,1 5,4ZM9,16V8H13A2.5,2.5 0 0,1 13,13H9"),
            SubcategoryItem("Toll Charges", "M3,10H21M5,10V19H19V10M8,19V14H16V19M5,6H19V10H5Z"),
            SubcategoryItem("Vehicle Maintenance", "M14.7,6.3A4,4 0 0,0 9.5,11.5L4,17L7,20L12.5,14.5A4,4 0 0,0 17.7,9.3L15,12L12,9Z"),
            SubcategoryItem("Vehicle Washing", "M12,3C9,7 6,10.5 6,14A6,6 0 0,0 18,14C18,10.5 15,7 12,3ZM9,14H15M12,11V17"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        ),
        "Shopping" to listOf(
            SubcategoryItem("Clothing", "M9,4L12,6L15,4L20,7L18,11L16,10V20H8V10L6,11L4,7Z"),
            SubcategoryItem("Footwear", "M3,17H21V19H3ZM5,17V10L9,10L12,14L19,15V17"),
            SubcategoryItem("Accessories", "M12,4A3.5,3.5 0 0,1 15.5,7.5V9H8.5V7.5A3.5,3.5 0 0,1 12,4ZM6,9H18L19,20H5ZM9.5,13A2.5,2.5 0 1,0 14.5,13"),
            SubcategoryItem("Electronics & Gadgets", "M4,6H20V16H4ZM2,19H22"),
            SubcategoryItem("Home Appliances", "M5,4H19V20H5ZM5,9H19M9,14A3,3 0 1,0 15,14A3,3 0 0,0 9,14Z"),
            SubcategoryItem("Personal Care", "M9,4H15V7H9ZM7,7H17V20H7ZM10,12H14M12,10V14"),
            SubcategoryItem("Household Items", "M3,11L12,3L21,11M6,10V20H18V10M10,20V14H14V20"),
            SubcategoryItem("Furniture", "M4,11V17H20V11M6,11V8A2,2 0 0,1 8,6H16A2,2 0 0,1 18,8V11M6,17V20M18,17V20M4,14H20"),
            SubcategoryItem("Kitchen Items", "M5,9H19V16A4,4 0 0,1 15,20H9A4,4 0 0,1 5,16ZM3,9H21M9,6V4M12,6V3M15,6V4"),
            SubcategoryItem("Stationery", "M4,20L8,19L19,8L16,5L5,16ZM14,7L17,10"),
            SubcategoryItem("Sports & Fitness", "M3,10V14M6,7V17M18,7V17M21,10V14M6,12H18"),
            SubcategoryItem("Groceries", "M6,6H21L19.5,14H7.5ZM6,6L5,3H2M9,19A1,1 0 1,1 9,19.01M18,19A1,1 0 1,1 18,19.01"),
            SubcategoryItem("Gifts", "M4,10H20V20H4ZM3,7H21V10H3ZM12,7V20M12,7C10,7 8,6 8,4.5C8,3.5 9,3 10,3.5C11,4 12,7 12,7ZM12,7C14,7 16,6 16,4.5C16,3.5 15,3 14,3.5C13,4 12,7 12,7Z"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        ),
        "Bills" to listOf(
            SubcategoryItem("Electricity", "M13,2L4,14H11L10,22L20,10H13Z"),
            SubcategoryItem("Mobile", "M8,3H16A1,1 0 0,1 17,4V20A1,1 0 0,1 16,21H8A1,1 0 0,1 7,20V4A1,1 0 0,1 8,3ZM11,18H13"),
            SubcategoryItem("Internet", "M2,9C7,4 17,4 22,9M5.5,12.5C9,9 15,9 18.5,12.5M9,16C10.5,14.5 13.5,14.5 15,16M12,19H12.01"),
            SubcategoryItem("DTH/Cable", "M4,7H20V18H4ZM8,3L12,7L16,3M9,21H15"),
            SubcategoryItem("Water Bill", "M12,3C9,7 6,10.5 6,14A6,6 0 0,0 18,14C18,10.5 15,7 12,3Z"),
            SubcategoryItem("Gas Bill", "M12,3C14,6 17,9 17,13.5A5,5 0 0,1 7,13.5C7,10.5 9,8.5 10,7C10,9 11,10 12,10C12,8 12,5.5 12,3Z"),
            SubcategoryItem("House Rent", "M3,11L12,3L21,11M6,10V20H18V10M11,15A2,2 0 1,1 11,15.01M13,15H16"),
            SubcategoryItem("House Maintenance", "M3,11L12,3L21,11M6,10V20H18V10M10,16L14,12M10,12L14,16"),
            SubcategoryItem("Credit Card", "M3,6H21V18H3ZM3,10H21M7,14H10"),
            SubcategoryItem("Insurance", "M12,3L5,6V11.5C5,16 8,19.5 12,21C16,19.5 19,16 19,11.5V6ZM9,12L11,14L15,10"),
            SubcategoryItem("Subscriptions", "M4,5H20V16H4ZM9,20H15M10,8.5L15,10.5L10,12.5Z"),
            SubcategoryItem("EMI", "M4,9L12,4L20,9ZM5,11V17M9,11V17M15,11V17M19,11V17M3,19H21"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        ),
        "Health" to listOf(
            SubcategoryItem("Doctor", "M6,4V9A4,4 0 0,0 14,9V4M10,13V17A3,3 0 0,0 16,17V15M16,15A2,2 0 1,1 16,14.99"),
            SubcategoryItem("Medicine", "M8,16L16,8A3.5,3.5 0 0,0 11,3L3,11A3.5,3.5 0 0,0 8,16ZM9.5,9.5L14.5,14.5"),
            SubcategoryItem("Fitness", "M3,10V14M6,7V17M18,7V17M21,10V14M6,12H18"),
            SubcategoryItem("Checkup", "M12,20C12,20 4,14.5 4,9A4.5,4.5 0 0,1 12,6.5A4.5,4.5 0 0,1 20,9C20,14.5 12,20 12,20ZM8,11H10L11.5,8.5L13,13.5L14.5,11H16"),
            SubcategoryItem("Dental", "M8,4C6,4 5,6 5,8C5,11 6.5,14 7.5,19C8,20.5 9.5,20.5 10,19L11,15H13L14,19C14.5,20.5 16,20.5 16.5,19C17.5,14 19,11 19,8C19,6 18,4 16,4C14,4 13,5 12,5C11,5 10,4 8,4Z"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        ),
        "Entertainment" to listOf(
            SubcategoryItem("Movies", "M3,6H21V18H3ZM7,6V18M17,6V18M3,10H7M3,14H7M17,10H21M17,14H21"),
            SubcategoryItem("Games", "M6,8H18A3,3 0 0,1 21,11V14A3,3 0 0,1 18,17H16L14,14H10L8,17H6A3,3 0 0,1 3,14V11A3,3 0 0,1 6,8ZM8,11V13M7,12H9M15,11.5H15.01M17,13H17.01"),
            SubcategoryItem("Music", "M9,18V6L19,4V16M9,18A2,2 0 1,1 5,18A2,2 0 0,1 9,18ZM19,16A2,2 0 1,1 15,16A2,2 0 0,1 19,16Z"),
            SubcategoryItem("Events", "M3,9A2,2 0 0,0 3,15V18H21V15A2,2 0 0,0 21,9V6H3ZM14,6V18"),
            SubcategoryItem("Travel", "M12,3A6,6 0 0,1 18,9C18,14 12,21 12,21C12,21 6,14 6,9A6,6 0 0,1 12,3ZM12,9A2,2 0 1,1 12,9.01"),
            SubcategoryItem("Other", "M6,12A1.5,1.5 0 1,1 6.01,12M12,12A1.5,1.5 0 1,1 12.01,12M18,12A1.5,1.5 0 1,1 18.01,12")
        )
    )

    // Preserve icons and lookup for previously saved subcategory labels.
    private val legacyAliases: Map<String, Map<String, String>> = mapOf(
        "Food" to mapOf(
            "milk" to "Milk & Dairy"
        ),
        "Transport" to mapOf(
            "fuel" to "Petrol",
            "transit" to "Bus",
            "vehcicle maintainance" to "Vehicle Maintenance"
        ),
        "Shopping" to mapOf(
            "electronics" to "Electronics & Gadgets",
            "home" to "Household Items",
            "watches" to "Accessories",
            "bags" to "Accessories",
            "belts" to "Accessories",
            "wallet" to "Accessories",
            "wallets" to "Accessories"
        ),
        "Bills" to mapOf(
            "card" to "Credit Card",
            "credit card bill" to "Credit Card",
            "streaming" to "Subscriptions",
            "house maintainance" to "House Maintenance"
        )
    )

    fun itemsFor(category: String): List<SubcategoryItem> = byCategory[category].orEmpty()

    fun findItem(category: String, subcategory: String?): SubcategoryItem? {
        if (subcategory.isNullOrBlank()) return null
        val list = byCategory[category] ?: return null
        list.firstOrNull { it.name.equals(subcategory, ignoreCase = true) }?.let { return it }
        val alias = legacyAliases[category]?.get(subcategory.trim().lowercase())
        return alias?.let { target -> list.firstOrNull { it.name.equals(target, ignoreCase = true) } }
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

            @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT"))
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    fun buildIconChipGrid(
        activity: Activity,
        category: String,
        selectedSubcategory: String?,
        onSelect: (String?) -> Unit
    ): ViewGroup {
        val palette = AppTheme.palette(activity)
        val green = palette.primaryText
        val greenBg = palette.primaryLight
        val ink = palette.ink
        val muted = palette.muted
        val line = palette.line
        val cardBg = palette.canvas
        val rippleColor = Color.argb(24, Color.red(green), Color.green(green), Color.blue(green))

        val resolvedSelected = findItem(category, selectedSubcategory)?.name ?: selectedSubcategory
        val items = itemsFor(category)
        val cols = if (items.size <= 5) items.size.coerceAtLeast(1) else GRID_COLUMNS

        val grid = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val rows = items.chunked(cols)
        rows.forEachIndexed { rowIndex, rowItems ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIndex in 0 until cols) {
                val item = rowItems.getOrNull(colIndex)
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (colIndex > 0) marginStart = dp(activity, 3)
                    if (colIndex < cols - 1) marginEnd = dp(activity, 3)
                }
                if (item == null) {
                    row.addView(View(activity), lp)
                    continue
                }
                val isSelected = item.name.equals(resolvedSelected, ignoreCase = true)
                val contentBg = GradientDrawable().apply {
                    setColor(if (isSelected) greenBg else cardBg)
                    cornerRadius = dp(activity, 13).toFloat()
                    setStroke(dp(activity, if (isSelected) 2 else 1), if (isSelected) green else line)
                }
                val maskBg = GradientDrawable().apply {
                    setColor(AppTheme.current.surface)
                    cornerRadius = dp(activity, 13).toFloat()
                }
                val chip = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumHeight = dp(activity, 62)
                    setPadding(dp(activity, 4), dp(activity, 8), dp(activity, 4), dp(activity, 7))
                    background = RippleDrawable(ColorStateList.valueOf(rippleColor), contentBg, maskBg)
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
                        if (isSelected) setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setLineSpacing(0f, 0.95f)
                        setPadding(0, dp(activity, 4), 0, 0)
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                row.addView(chip, lp)
            }
            val rowLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (rowIndex < rows.lastIndex) bottomMargin = dp(activity, 6)
            }
            grid.addView(row, rowLp)
        }
        return grid
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
