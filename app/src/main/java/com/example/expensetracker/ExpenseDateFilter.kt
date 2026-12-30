package com.example.expensetracker

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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
        private val green = Color.rgb(40, 92, 73)
        private val ink = Color.rgb(32, 47, 43)
        private val line = Color.rgb(229, 235, 231)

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
                    Mode.ALL_TIME, Mode.CUSTOM_RANGE -> true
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
                        setColor(if (active) green else Color.WHITE)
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

        val green = Color.rgb(40, 92, 73)
        val ink = Color.rgb(32, 47, 43)
        val muted = Color.rgb(111, 126, 120)
        val line = Color.rgb(229, 235, 231)

        fun dateField(cal: Calendar): TextView = TextView(activity).apply {
            text = displayFmt.format(cal.time)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setPadding(dp(activity, 13), dp(activity, 12), dp(activity, 13), dp(activity, 12))
            background = GradientDrawable().apply {
                setColor(Color.rgb(247, 249, 247))
                cornerRadius = dp(activity, 12).toFloat()
                setStroke(dp(activity, 1), line)
            }
            isClickable = true
            isFocusable = true
        }

        val startText = dateField(startCal)
        val endText = dateField(endCal)
        val errorText = TextView(activity).apply {
            textSize = 12f
            setTextColor(Color.rgb(176, 49, 57))
            setPadding(0, dp(activity, 8), 0, 0)
        }

        startText.setOnClickListener {
            DatePickerDialog(
                activity,
                { _, y, m, d ->
                    startCal.set(y, m, d)
                    startText.text = displayFmt.format(startCal.time)
                    errorText.text = ""
                },
                startCal.get(Calendar.YEAR),
                startCal.get(Calendar.MONTH),
                startCal.get(Calendar.DAY_OF_MONTH)
            ).apply {
                datePicker.maxDate = today.timeInMillis
            }.show()
        }

        endText.setOnClickListener {
            DatePickerDialog(
                activity,
                { _, y, m, d ->
                    endCal.set(y, m, d)
                    endText.text = displayFmt.format(endCal.time)
                    errorText.text = ""
                },
                endCal.get(Calendar.YEAR),
                endCal.get(Calendar.MONTH),
                endCal.get(Calendar.DAY_OF_MONTH)
            ).apply {
                datePicker.maxDate = today.timeInMillis
            }.show()
        }

        fun lbl(t: String) = TextView(activity).apply {
            text = t
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(muted)
            setPadding(0, 0, 0, dp(activity, 4))
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), 0)
            addView(lbl("From date"))
            addView(startText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(activity, 12)
            })
            addView(lbl("To date"))
            addView(endText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(errorText)
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Custom date range")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                setTextColor(green)
                setOnClickListener {
                    val startStr = storageFmt.format(startCal.time)
                    val endStr = storageFmt.format(endCal.time)
                    if (startStr > endStr) {
                        errorText.text = "Start date must be on or before end date."
                        return@setOnClickListener
                    }
                    dialog.dismiss()
                    onApply(Filter(Mode.CUSTOM_RANGE, startStr, endStr))
                }
            }
        }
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
