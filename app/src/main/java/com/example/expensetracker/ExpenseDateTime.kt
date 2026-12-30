package com.example.expensetracker

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal object ExpenseDateTime {
    private const val STORAGE_PATTERN = "yyyy-MM-dd'T'HH:mm"
    private const val STORAGE_SECONDS_PATTERN = "yyyy-MM-dd'T'HH:mm:ss"
    private const val LEGACY_SPACE_PATTERN = "yyyy-MM-dd HH:mm"
    private const val LEGACY_DATE_PATTERN = "yyyy-MM-dd"

    private val ink = Color.rgb(32, 47, 43)
    private val line = Color.rgb(229, 235, 231)
    private val fieldBg = Color.rgb(247, 249, 247)

    fun now(): Calendar = Calendar.getInstance().apply {
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun formatForStorage(calendar: Calendar): String =
        SimpleDateFormat(STORAGE_PATTERN, Locale.US).format(calendar.time)

    fun parseToCalendar(raw: String): Calendar {
        val trimmed = raw.trim()
        val parsed = parseDate(trimmed) ?: return now()
        val result = Calendar.getInstance().apply { time = parsed }
        if (!hasTimeComponent(trimmed)) {
            val current = Calendar.getInstance()
            result.set(Calendar.HOUR_OF_DAY, current.get(Calendar.HOUR_OF_DAY))
            result.set(Calendar.MINUTE, current.get(Calendar.MINUTE))
        }
        result.set(Calendar.SECOND, 0)
        result.set(Calendar.MILLISECOND, 0)
        return result
    }

    fun formatForRow(raw: String): String {
        val trimmed = raw.trim()
        val parsed = parseDate(trimmed) ?: return raw
        val itemCal = Calendar.getInstance().apply { time = parsed }
        val sameYear = itemCal.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)
        val hasTime = hasTimeComponent(trimmed)
        val pattern = when {
            sameYear && hasTime -> "MMM d, h:mm a"
            sameYear -> "MMM d"
            hasTime -> "MMM d ''yy, h:mm a"
            else -> "MMM d, yyyy"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(parsed)
    }

    fun formatDateLabel(calendar: Calendar): String =
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(calendar.time)

    fun formatTimeLabel(activity: Activity, calendar: Calendar): String {
        val pattern = if (DateFormat.is24HourFormat(activity)) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(calendar.time)
    }

    fun buildPickerRow(
        activity: Activity,
        selected: Calendar,
        onChanged: () -> Unit = {}
    ): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dateField = createPickerField(activity, formatDateLabel(selected)).apply {
            contentDescription = "Select expense date"
        }
        val timeField = createPickerField(activity, formatTimeLabel(activity, selected)).apply {
            contentDescription = "Select expense time"
        }

        dateField.setOnClickListener {
            showDatePicker(activity, selected) {
                dateField.text = formatDateLabel(selected)
                onChanged()
            }
        }
        timeField.setOnClickListener {
            showTimePicker(activity, selected) {
                timeField.text = formatTimeLabel(activity, selected)
                onChanged()
            }
        }

        row.addView(
            dateField,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply {
                marginEnd = dp(activity, 5)
            }
        )
        row.addView(
            timeField,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(activity, 5)
            }
        )
        return row
    }

    private fun showDatePicker(activity: Activity, target: Calendar, onPicked: () -> Unit) {
        val dialog = DatePickerDialog(
            activity,
            { _, year, month, dayOfMonth ->
                target.set(Calendar.YEAR, year)
                target.set(Calendar.MONTH, month)
                target.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                onPicked()
            },
            target.get(Calendar.YEAR),
            target.get(Calendar.MONTH),
            target.get(Calendar.DAY_OF_MONTH)
        )
        dialog.datePicker.maxDate = endOfTodayMillis()
        dialog.show()
    }

    private fun showTimePicker(activity: Activity, target: Calendar, onPicked: () -> Unit) {
        TimePickerDialog(
            activity,
            { _, hourOfDay, minute ->
                target.set(Calendar.HOUR_OF_DAY, hourOfDay)
                target.set(Calendar.MINUTE, minute)
                target.set(Calendar.SECOND, 0)
                target.set(Calendar.MILLISECOND, 0)
                onPicked()
            },
            target.get(Calendar.HOUR_OF_DAY),
            target.get(Calendar.MINUTE),
            DateFormat.is24HourFormat(activity)
        ).show()
    }

    private fun endOfTodayMillis(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    private fun hasTimeComponent(value: String): Boolean =
        value.contains('T') || value.contains(' ')

    private fun parseDate(value: String): Date? {
        val patterns = listOf(
            STORAGE_PATTERN,
            STORAGE_SECONDS_PATTERN,
            LEGACY_SPACE_PATTERN,
            LEGACY_DATE_PATTERN
        )
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = format.parse(value)
                if (parsed != null) return parsed
            } catch (_: Exception) {
                // Try next format.
            }
        }
        return null
    }

    private fun createPickerField(activity: Activity, textValue: String): TextView =
        TextView(activity).apply {
            text = textValue
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
            background = GradientDrawable().apply {
                setColor(fieldBg)
                cornerRadius = dp(activity, 14).toFloat()
                setStroke(dp(activity, 1), line)
            }
            isClickable = true
            isFocusable = true
        }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
