package com.example.expensetracker

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal object ExpenseDateFilter {
    private const val EXTRA_MODE = "expense_filter_mode"
    private const val EXTRA_START = "expense_filter_start"
    private const val EXTRA_END = "expense_filter_end"

    enum class Mode {
        ALL_TIME,
        THIS_MONTH,
        PREV_MONTH,
        TWO_MONTHS_AGO,
        LAST_AND_THIS_MONTH,
        PREV_TWO_MONTHS,
        LAST_THREE_MONTHS,
        THIS_YEAR,
        PREV_YEAR,
        CUSTOM_RANGE;

        fun chipText(filter: Filter): String = when (this) {
            ALL_TIME -> "All time"
            THIS_MONTH -> "This month"
            PREV_MONTH -> "Last month"
            TWO_MONTHS_AGO -> shortMonthYear(-2)
            LAST_AND_THIS_MONTH -> "${shortMonth(-1)} – ${shortMonth(0)}"
            PREV_TWO_MONTHS -> "${shortMonth(-2)} – ${shortMonth(-1)}"
            LAST_THREE_MONTHS -> "${shortMonth(-2)} – ${shortMonth(0)}"
            THIS_YEAR -> "This year"
            PREV_YEAR -> "Last year"
            CUSTOM_RANGE -> filter.chipTextForRange()
        }
    }

    data class Filter(
        val mode: Mode = Mode.ALL_TIME,
        val startDate: String? = null,
        val endDate: String? = null
    ) {
        fun matches(rawDate: String): Boolean {
            if (mode == Mode.ALL_TIME) return true
            val dateOnly = normalizeDateOnly(rawDate)
            val ym = dateOnly.take(7)
            return when (mode) {
                Mode.ALL_TIME -> true
                Mode.THIS_MONTH -> ym == monthPrefix(0)
                Mode.PREV_MONTH -> ym == monthPrefix(-1)
                Mode.TWO_MONTHS_AGO -> ym == monthPrefix(-2)
                Mode.LAST_AND_THIS_MONTH -> ym == monthPrefix(-1) || ym == monthPrefix(0)
                Mode.PREV_TWO_MONTHS -> ym == monthPrefix(-2) || ym == monthPrefix(-1)
                Mode.LAST_THREE_MONTHS -> ym == monthPrefix(-2) || ym == monthPrefix(-1) || ym == monthPrefix(0)
                Mode.THIS_YEAR -> dateOnly.startsWith(currentYearPrefix())
                Mode.PREV_YEAR -> dateOnly.startsWith(previousYearPrefix())
                Mode.CUSTOM_RANGE -> {
                    val start = startDate ?: return true
                    val end = endDate ?: return true
                    dateOnly in start..end
                }
            }
        }

        fun displayLabel(): String = when (mode) {
            Mode.ALL_TIME -> "All time"
            Mode.THIS_MONTH -> monthDisplay(0)
            Mode.PREV_MONTH -> monthDisplay(-1)
            Mode.TWO_MONTHS_AGO -> monthDisplay(-2)
            Mode.LAST_AND_THIS_MONTH -> monthSpanDisplay(-1, 0)
            Mode.PREV_TWO_MONTHS -> monthSpanDisplay(-2, -1)
            Mode.LAST_THREE_MONTHS -> monthSpanDisplay(-2, 0)
            Mode.THIS_YEAR -> currentYearPrefix()
            Mode.PREV_YEAR -> previousYearPrefix()
            Mode.CUSTOM_RANGE -> formatRangeLabel(startDate, endDate)
        }

        fun chipTextForRange(): String {
            if (mode != Mode.CUSTOM_RANGE || startDate.isNullOrBlank() || endDate.isNullOrBlank()) {
                return "Range ▾"
            }
            return formatRangeLabel(startDate, endDate, short = true)
        }

        fun putIntoIntent(intent: Intent): Intent = intent
            .putExtra(EXTRA_MODE, mode.name)
            .putExtra(EXTRA_START, startDate)
            .putExtra(EXTRA_END, endDate)
    }

    fun fromIntent(intent: Intent): Filter {
        val modeName = intent.getStringExtra(EXTRA_MODE) ?: return Filter()
        val mode = runCatching { Mode.valueOf(modeName) }.getOrDefault(Mode.ALL_TIME)
        return Filter(
            mode = mode,
            startDate = intent.getStringExtra(EXTRA_START),
            endDate = intent.getStringExtra(EXTRA_END)
        )
    }

    fun filterExpenses(expenses: List<Expense>, filter: Filter): List<Expense> =
        if (filter.mode == Mode.ALL_TIME) expenses else expenses.filter { filter.matches(it.date) }

    class FilterBarController(
        val container: FrameLayout,
        private val activity: Activity,
        private val onFilterChanged: (Filter) -> Unit
    ) {
        private var currentFilter: Filter = Filter()
        private var currentExpenses: List<Expense> = emptyList()
        private var initialized = false
        private var scrollView: HorizontalScrollView? = null
        private val chipViews = linkedMapOf<Mode, TextView>()
        private val green get() = AppTheme.current.primary
        private val ink get() = AppTheme.current.ink
        private val line get() = AppTheme.current.line

        private fun ensureBuilt() {
            if (initialized) return
            initialized = true
            container.removeAllViews()
            chipViews.clear()

            val scroll = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
            }
            scrollView = scroll
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            Mode.entries.forEach { mode ->
                val chip = TextView(activity).apply {
                    textSize = 12.5f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setPadding(dp(activity, 13), dp(activity, 8), dp(activity, 13), dp(activity, 8))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (mode == Mode.CUSTOM_RANGE) {
                            showRangePickerDialog(activity, currentFilter) { picked ->
                                render(picked, currentExpenses, ensureVisible = true)
                                onFilterChanged(picked)
                            }
                        } else if (currentFilter.mode != mode) {
                            val next = Filter(mode = mode)
                            render(next, currentExpenses, ensureVisible = true)
                            onFilterChanged(next)
                        }
                    }
                }
                chipViews[mode] = chip
                row.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            scroll.addView(row)
            container.addView(
                scroll,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        private fun scrollChipIntoView(mode: Mode) {
            val scroll = scrollView ?: return
            val chip = chipViews[mode] ?: return
            if (chip.visibility != View.VISIBLE) return
            scroll.post {
                val viewportWidth = scroll.width
                if (viewportWidth <= 0) return@post
                val targetX = (chip.left - (viewportWidth - chip.width) / 2).coerceAtLeast(0)
                val maxScroll = (scroll.getChildAt(0)?.width ?: 0) - viewportWidth
                scroll.smoothScrollTo(targetX.coerceAtMost(maxScroll.coerceAtLeast(0)), 0)
            }
        }

        fun render(
            filter: Filter,
            expenses: List<Expense> = currentExpenses,
            ensureVisible: Boolean = false
        ) {
            val wasBuilt = initialized
            currentExpenses = expenses
            val modeChanged = currentFilter.mode != filter.mode
            currentFilter = filter
            ensureBuilt()

            if (expenses.isEmpty()) {
                container.visibility = View.GONE
                return
            }
            container.visibility = View.VISIBLE

            var firstVisibleAssigned = false
            chipViews.forEach { (mode, chip) ->
                val active = currentFilter.mode == mode
                val hasMatching = when (mode) {
                    Mode.ALL_TIME, Mode.THIS_MONTH, Mode.CUSTOM_RANGE -> true
                    else -> expenses.any { Filter(mode = mode).matches(it.date) }
                }
                val visible = active || hasMatching
                chip.visibility = if (visible) View.VISIBLE else View.GONE
                if (visible) {
                    (chip.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                        lp.marginStart = if (firstVisibleAssigned) dp(activity, 7) else 0
                        chip.layoutParams = lp
                    }
                    firstVisibleAssigned = true
                    chip.text = mode.chipText(currentFilter)
                    chip.setTextColor(if (active) Color.WHITE else ink)
                    chip.background = GradientDrawable().apply {
                        setColor(if (active) green else AppTheme.current.surface)
                        cornerRadius = dp(activity, 20).toFloat()
                        if (!active) setStroke(dp(activity, 1), line)
                    }
                }
            }
            if (ensureVisible || (!wasBuilt && currentFilter.mode != Mode.ALL_TIME) || modeChanged) {
                scrollChipIntoView(currentFilter.mode)
            }
        }
    }

    fun showRangePickerDialog(
        activity: Activity,
        existing: Filter,
        onApply: (Filter) -> Unit
    ) {
        val storageFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val displayFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        val today = Calendar.getInstance()

        val startCal = existing.startDate?.let { parseIsoDate(it) }
            ?: Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -29) }
        val endCal = existing.endDate?.let { parseIsoDate(it) }
            ?: Calendar.getInstance()

        val palette = AppTheme.palette(activity)
        val green = palette.primary
        val accent = palette.primaryText
        val ink = palette.ink
        val muted = palette.muted
        val line = palette.line
        val surface = palette.surface
        val canvas = palette.canvas

        val calendarPath = "M7,3V6M17,3V6M4,9H20M5,5H19A1,1 0 0,1 20,6V20A1,1 0 0,1 19,21H5A1,1 0 0,1 4,20V6A1,1 0 0,1 5,5Z"
        val chevronPath = "M6,9L12,15L18,9"

        fun dateField(cal: Calendar): Pair<LinearLayout, TextView> {
            val valueText = TextView(activity).apply {
                text = displayFmt.format(cal.time)
                textSize = 14.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(activity, 48)
                setPadding(dp(activity, 13), dp(activity, 10), dp(activity, 13), dp(activity, 10))
                background = GradientDrawable().apply {
                    setColor(canvas)
                    cornerRadius = dp(activity, 14).toFloat()
                    setStroke(dp(activity, 1), line)
                }
                isClickable = true
                isFocusable = true
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(calendarPath, accent))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    LinearLayout.LayoutParams(dp(activity, 17), dp(activity, 17)).apply {
                        marginEnd = dp(activity, 10)
                    }
                )
                addView(valueText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(chevronPath, muted))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    LinearLayout.LayoutParams(dp(activity, 15), dp(activity, 15)).apply {
                        marginStart = dp(activity, 8)
                    }
                )
            }
            return row to valueText
        }

        val (startRow, startText) = dateField(startCal)
        val (endRow, endText) = dateField(endCal)
        val errorText = TextView(activity).apply {
            textSize = 12f
            setTextColor(palette.dangerText)
            setPadding(0, dp(activity, 6), 0, 0)
            visibility = View.GONE
        }

        startRow.setOnClickListener {
            val dialog = DatePickerDialog(
                activity,
                { _, y, m, d ->
                    startCal.set(y, m, d)
                    startText.text = displayFmt.format(startCal.time)
                    errorText.text = ""
                    errorText.visibility = View.GONE
                },
                startCal.get(Calendar.YEAR),
                startCal.get(Calendar.MONTH),
                startCal.get(Calendar.DAY_OF_MONTH)
            ).apply {
                datePicker.maxDate = today.timeInMillis
            }
            dialog.show()
            ExpenseDateTime.stylePickerDialogButtons(dialog)
        }

        endRow.setOnClickListener {
            val dialog = DatePickerDialog(
                activity,
                { _, y, m, d ->
                    endCal.set(y, m, d)
                    endText.text = displayFmt.format(endCal.time)
                    errorText.text = ""
                    errorText.visibility = View.GONE
                },
                endCal.get(Calendar.YEAR),
                endCal.get(Calendar.MONTH),
                endCal.get(Calendar.DAY_OF_MONTH)
            ).apply {
                datePicker.maxDate = today.timeInMillis
            }
            dialog.show()
            ExpenseDateTime.stylePickerDialogButtons(dialog)
        }

        fun lbl(t: String) = TextView(activity).apply {
            text = t.uppercase(Locale.getDefault())
            textSize = 10.5f
            letterSpacing = 0.07f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(muted)
            setPadding(0, 0, 0, dp(activity, 5))
        }

        lateinit var dialog: AlertDialog

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 20), dp(activity, 20), dp(activity, 18))
            background = GradientDrawable().apply {
                setColor(surface)
                cornerRadius = dp(activity, 22).toFloat()
                setStroke(dp(activity, 1), line)
            }
            addView(
                TextView(activity).apply {
                    text = "Custom date range"
                    textSize = 19f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ink)
                }
            )
            addView(
                TextView(activity).apply {
                    text = "Choose start and end dates to filter expenses."
                    textSize = 12.5f
                    setTextColor(muted)
                    setPadding(0, dp(activity, 3), 0, dp(activity, 16))
                }
            )
            addView(lbl("From date"))
            addView(
                startRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            )
            addView(lbl("To date"))
            addView(
                endRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(errorText)

            val buttonRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(0, dp(activity, 18), 0, 0)
                addView(
                    TextView(activity).apply {
                        text = "Cancel"
                        textSize = 14f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(muted)
                        setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 10))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { dialog.dismiss() }
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(activity, 6) }
                )
                addView(
                    TextView(activity).apply {
                        text = "Apply"
                        textSize = 14f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        setPadding(dp(activity, 22), dp(activity, 11), dp(activity, 22), dp(activity, 11))
                        background = GradientDrawable().apply {
                            setColor(green)
                            cornerRadius = dp(activity, 14).toFloat()
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            val startStr = storageFmt.format(startCal.time)
                            val endStr = storageFmt.format(endCal.time)
                            if (startStr > endStr) {
                                errorText.text = "Start date must be on or before end date."
                                errorText.visibility = View.VISIBLE
                                return@setOnClickListener
                            }
                            dialog.dismiss()
                            onApply(Filter(Mode.CUSTOM_RANGE, startStr, endStr))
                        }
                    }
                )
            }
            addView(buttonRow)
        }

        val outerWrap = FrameLayout(activity).apply {
            setPadding(dp(activity, 18), dp(activity, 18), dp(activity, 18), dp(activity, 18))
            addView(
                container,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        dialog = AlertDialog.Builder(activity)
            .setView(outerWrap)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun normalizeDateOnly(raw: String): String {
        val trimmed = raw.trim()
        return if (Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(trimmed)) {
            trimmed.take(10)
        } else {
            SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(ExpenseDateTime.parseToCalendar(trimmed).time)
        }
    }

    private fun parseIsoDate(iso: String): Calendar? {
        val parsed = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)
        }.getOrNull() ?: return null
        return Calendar.getInstance().apply { time = parsed }
    }

    private fun monthCal(offsetMonths: Int): Calendar =
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, offsetMonths)
        }

    private fun monthPrefix(offsetMonths: Int): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(monthCal(offsetMonths).time)

    private fun shortMonth(offsetMonths: Int): String =
        SimpleDateFormat("MMM", Locale.getDefault()).format(monthCal(offsetMonths).time)

    private fun shortMonthYear(offsetMonths: Int): String =
        SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(monthCal(offsetMonths).time)

    private fun monthSpanDisplay(startOffset: Int, endOffset: Int): String {
        val start = monthCal(startOffset)
        val end = monthCal(endOffset)
        val sameYear = start.get(Calendar.YEAR) == end.get(Calendar.YEAR)
        val startFmt = if (sameYear) "MMM" else "MMM yyyy"
        val startText = SimpleDateFormat(startFmt, Locale.getDefault()).format(start.time)
        val endText = SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(end.time)
        return "$startText – $endText"
    }

    private fun currentYearPrefix(): String =
        Calendar.getInstance().get(Calendar.YEAR).toString()

    private fun previousYearPrefix(): String =
        (Calendar.getInstance().get(Calendar.YEAR) - 1).toString()

    private fun monthDisplay(offsetMonths: Int): String =
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(monthCal(offsetMonths).time)

    private fun formatRangeLabel(startIso: String?, endIso: String?, short: Boolean = false): String {
        if (startIso.isNullOrBlank() || endIso.isNullOrBlank()) return "Custom range"
        val start = parseIsoDate(startIso) ?: return "$startIso – $endIso"
        val end = parseIsoDate(endIso) ?: return "$startIso – $endIso"
        val sameYear = start.get(Calendar.YEAR) == end.get(Calendar.YEAR)
        val curYear = Calendar.getInstance().get(Calendar.YEAR)
        val startPattern = if (sameYear) "MMM d" else "MMM d, yy"
        val endPattern = when {
            short && sameYear && end.get(Calendar.YEAR) == curYear -> "MMM d"
            short -> "MMM d, yy"
            else -> "MMM d, yyyy"
        }
        val startText = SimpleDateFormat(startPattern, Locale.getDefault()).format(start.time)
        val endText = SimpleDateFormat(endPattern, Locale.getDefault()).format(end.time)
        return "$startText – $endText"
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
