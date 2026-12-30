package com.example.expensetracker

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale

internal object ExpenseRowUi {
    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val line = Color.rgb(229, 235, 231)

    fun groupExpensesForDisplay(expenses: List<Expense>): List<List<Expense>> {
        val grouped = LinkedHashMap<String, MutableList<Expense>>()
        expenses.forEach { expense ->
            val key = expense.splitId?.takeIf { it.isNotBlank() }?.let { "split:$it" }
                ?: "single:${expense.id}"
            grouped.getOrPut(key) { mutableListOf() } += expense
        }
        return grouped.values.toList()
    }

    fun isCurrentUser(group: ExpenseGroup?, member: GroupMember): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        return member.userUid == user.uid ||
            member.id == user.uid ||
            member.email?.equals(user.email, ignoreCase = true) == true ||
            (member.id == "owner" && group?.ownerUid == user.uid)
    }

    fun displayMemberName(group: ExpenseGroup?, member: GroupMember): String =
        if (isCurrentUser(group, member)) "You" else member.name

    fun paidByUidFor(group: ExpenseGroup?, payer: GroupMember): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return payer.userUid ?: user.uid.takeIf { isCurrentUser(group, payer) }
    }

    fun buildTransactionRow(
        activity: Activity,
        items: List<Expense>,
        memberNames: Map<String, String>,
        focusMemberId: String? = null,
        onClick: () -> Unit
    ): LinearLayout {
        val first = items.first()
        val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
        val totalAmount = if (isShared) items.sumOf { it.amount } else first.amount

        var primaryAmount = totalAmount
        var shareSubtitle: String? = null
        var primaryAmountColor = ink
        if (focusMemberId != null) {
            when {
                isShared && items.size > 1 -> {
                    primaryAmount = items.filter { it.paidByMemberId == focusMemberId }.sumOf { it.amount }
                    shareSubtitle = "of ₹${formatAmount(totalAmount)}"
                }
                isSplit -> {
                    val paid = first.resolvedPayers
                        .filter { it.memberId == focusMemberId }
                        .sumOf { it.amount }
                    val owed = first.splitShares
                        .filter { it.memberId == focusMemberId }
                        .sumOf { it.amount }
                    val net = paid - owed
                    val otherPayers = first.resolvedPayers
                        .filter { it.memberId != focusMemberId }
                        .map { memberNames[it.memberId] ?: "Unknown" }
                        .distinct()
                    when {
                        net > 0.009 -> {
                            primaryAmount = paid
                            primaryAmountColor = ink
                            shareSubtitle = "gets back ₹${formatAmount(net)}"
                        }
                        net < -0.009 -> {
                            primaryAmount = if (paid > 0.0) paid else owed
                            primaryAmountColor = if (paid > 0.0) ink else Color.rgb(176, 49, 57)
                            val toWho = otherPayers.joinToString(", ").ifBlank { "payer" }
                            shareSubtitle = "owes ₹${formatAmount(-net)} to $toWho"
                        }
                        else -> {
                            primaryAmount = paid
                            primaryAmountColor = ink
                            shareSubtitle = "settled"
                        }
                    }
                }
            }
        }

        val memberTags: List<String> = when {
            isShared -> items.map { it.paidByMemberId }.distinct().map { id ->
                memberNames[id] ?: "Unknown"
            }
            isSplit -> {
                val payerIds = first.resolvedPayers.map { it.memberId }.distinct()
                val payerTags = payerIds.map { id ->
                    val name = memberNames[id] ?: "Unknown"
                    "$name paid"
                }
                val otherTags = first.splitShares
                    .map { it.memberId }
                    .filter { it !in payerIds }
                    .distinct()
                    .map { id -> memberNames[id] ?: "Unknown" }
                payerTags + otherTags
            }
            else -> listOf(memberNames[first.paidByMemberId] ?: "Unknown")
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 13), dp(activity, 13), dp(activity, 15), dp(activity, 13))
            background = rounded(activity, Color.WHITE, 18, line)
            isClickable = true
            isFocusable = true
        }
        val badgeColor = categoryColor(first.category)
        val subcategory = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
        val subcategoryItem = ExpenseSubcategories.findItem(first.category, subcategory)
        if (subcategoryItem != null) {
            row.addView(ImageView(activity).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(subcategoryItem.pathData, badgeColor))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10))
                background = rounded(activity, tint(badgeColor), 13)
            }, LinearLayout.LayoutParams(dp(activity, 42), dp(activity, 42)))
        } else {
            row.addView(TextView(activity).apply {
                text = categoryMark(first.category)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(badgeColor)
                background = rounded(activity, tint(badgeColor), 13)
            }, LinearLayout.LayoutParams(dp(activity, 42), dp(activity, 42)))
        }

        val details = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 12), 0, dp(activity, 8), 0)
        }
        val titleText = if (!subcategory.isNullOrBlank()) {
            "${first.category} · $subcategory"
        } else {
            first.category
        }
        details.addView(label(activity, titleText, 15f, ink, true))

        val tagsContainer = createTagWrapLayout(activity).apply {
            setPadding(0, dp(activity, 5), 0, 0)
        }
        val typeTag = when {
            isShared -> tagView(activity, "SHARED", green, Color.rgb(227, 241, 234))
            isSplit -> tagView(activity, "SPLIT", Color.rgb(107, 76, 154), Color.rgb(241, 234, 248))
            else -> tagView(activity, "SOLO", Color.rgb(47, 102, 144), Color.rgb(230, 240, 247))
        }
        tagsContainer.addView(typeTag)

        memberTags.forEach { memberName ->
            tagsContainer.addView(
                tagView(activity, memberName, Color.rgb(138, 90, 43), Color.rgb(244, 236, 226))
            )
        }
        details.addView(
            tagsContainer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val rightColumn = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        rightColumn.addView(
            label(activity, ExpenseDateTime.formatForRow(first.date), 11f, muted, false).apply {
                gravity = Gravity.END
                maxLines = 1
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
            }
        )
        rightColumn.addView(
            label(activity, "₹${formatAmount(primaryAmount)}", 15f, primaryAmountColor, true).apply {
                gravity = Gravity.END
                setPadding(0, dp(activity, 4), 0, 0)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.END
            }
        )
        if (!shareSubtitle.isNullOrBlank()) {
            rightColumn.addView(
                label(activity, shareSubtitle, 10.5f, muted, false).apply {
                    gravity = Gravity.END
                    setPadding(0, dp(activity, 2), 0, 0)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.END
                }
            )
        }
        row.addView(rightColumn)
        row.setOnClickListener { onClick() }
        return row
    }

    fun showItemOptions(
        activity: Activity,
        repository: FirestoreExpenseRepository,
        group: ExpenseGroup?,
        groupId: String,
        items: List<Expense>,
        memberNames: Map<String, String>,
        onChanged: () -> Unit
    ) {
        val first = items.first()
        val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
        val groupName = group?.name.orEmpty()
        if (isShared) {
            val total = items.sumOf { it.amount }
            val splitId = first.splitId
            AlertDialog.Builder(activity)
                .setTitle("${first.category} (Shared · ₹${formatAmount(total)})")
                .setItems(arrayOf("Edit shared", "Delete shared")) { _, choice ->
                    if (choice == 0) {
                        if (!splitId.isNullOrBlank()) {
                            activity.startActivity(
                                Intent(activity, AddExpenseActivity::class.java)
                                    .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(AddExpenseActivity.EXTRA_SPLIT_ID, splitId)
                            )
                        } else {
                            val labels = items.map { entry ->
                                val payerName = memberNames[entry.paidByMemberId] ?: "Unknown"
                                "$payerName · ₹${formatAmount(entry.amount)}"
                            }.toTypedArray()
                            AlertDialog.Builder(activity)
                                .setTitle("Shared contributions")
                                .setItems(labels) { _, index ->
                                    activity.startActivity(
                                        Intent(activity, AddExpenseActivity::class.java)
                                            .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
                                            .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
                                            .putExtra(AddExpenseActivity.EXTRA_EXPENSE_ID, items[index].id)
                                    )
                                }
                                .setPositiveButton("Close", null)
                                .show()
                        }
                    } else {
                        AlertDialog.Builder(activity)
                            .setMessage("Delete this entire shared expense (${items.size} contributions)?")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                repository.deleteSplitExpenses(groupId, items.map { it.id }) { result ->
                                    if (activity.isFinishing || activity.isDestroyed) return@deleteSplitExpenses
                                    result.onSuccess { onChanged() }
                                        .onFailure { error ->
                                            Log.w("ExpenseRowUi", "Delete shared expense failed", error)
                                            Toast.makeText(activity, "Couldn't delete shared expense.", Toast.LENGTH_LONG).show()
                                        }
                                }
                            }
                            .show()
                    }
                }
                .show()
        } else {
            val expense = items.first()
            val title = if (isSplit) "${expense.category} (Split · ₹${formatAmount(expense.amount)})" else expense.category
            AlertDialog.Builder(activity)
                .setTitle(title)
                .setItems(arrayOf("Edit", "Delete")) { _, choice ->
                    if (choice == 0) {
                        activity.startActivity(
                            Intent(activity, AddExpenseActivity::class.java)
                                .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
                                .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
                                .putExtra(AddExpenseActivity.EXTRA_EXPENSE_ID, expense.id)
                        )
                    } else {
                        AlertDialog.Builder(activity)
                            .setMessage("Delete this expense?")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                repository.deleteExpense(groupId, expense.id) { result ->
                                    if (activity.isFinishing || activity.isDestroyed) return@deleteExpense
                                    result.onSuccess { onChanged() }
                                        .onFailure { error ->
                                            Log.w("ExpenseRowUi", "Delete expense failed", error)
                                            Toast.makeText(activity, "Couldn't delete expense.", Toast.LENGTH_LONG).show()
                                        }
                                }
                            }
                            .show()
                    }
                }
                .show()
        }
    }

    private fun tagView(activity: Activity, textValue: String, textColor: Int, bgColor: Int) =
        TextView(activity).apply {
            text = textValue
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(activity, 7), dp(activity, 2), dp(activity, 7), dp(activity, 2))
            background = rounded(activity, bgColor, 6)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private fun createTagWrapLayout(activity: Activity): ViewGroup {
        val horizontalGap = dp(activity, 5)
        val verticalGap = dp(activity, 4)
        return object : ViewGroup(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                var lineWidth = 0
                var lineHeight = 0
                var totalHeight = paddingTop + paddingBottom
                var maxLineWidth = 0
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    measureChild(child, widthMeasureSpec, heightMeasureSpec)
                    val cw = child.measuredWidth
                    val ch = child.measuredHeight
                    if (lineWidth > 0 && maxWidth > 0 && lineWidth + horizontalGap + cw > maxWidth) {
                        maxLineWidth = maxOf(maxLineWidth, lineWidth)
                        totalHeight += lineHeight + verticalGap
                        lineWidth = cw
                        lineHeight = ch
                    } else {
                        if (lineWidth > 0) lineWidth += horizontalGap
                        lineWidth += cw
                        lineHeight = maxOf(lineHeight, ch)
                    }
                }
                if (childCount > 0) {
                    maxLineWidth = maxOf(maxLineWidth, lineWidth)
                    totalHeight += lineHeight
                }
                setMeasuredDimension(
                    resolveSize(maxLineWidth + paddingLeft + paddingRight, widthMeasureSpec),
                    resolveSize(totalHeight, heightMeasureSpec)
                )
            }

            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                val maxWidth = r - l - paddingLeft - paddingRight
                var x = paddingLeft
                var y = paddingTop
                var lineHeight = 0
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    val cw = child.measuredWidth
                    val ch = child.measuredHeight
                    if (x > paddingLeft && maxWidth > 0 && x - paddingLeft + cw > maxWidth) {
                        x = paddingLeft
                        y += lineHeight + verticalGap
                        lineHeight = 0
                    }
                    child.layout(x, y, x + cw, y + ch)
                    x += cw + horizontalGap
                    lineHeight = maxOf(lineHeight, ch)
                }
            }
        }
    }

    private fun label(activity: Activity, value: String, size: Float, color: Int, bold: Boolean) =
        TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun rounded(activity: Activity, color: Int, radiusDp: Int, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(activity, radiusDp).toFloat()
            stroke?.let { setStroke(dp(activity, 1), it) }
        }

    fun categoryColor(category: String): Int = when (category) {
        "Food" -> Color.rgb(204, 126, 73)
        "Transport" -> Color.rgb(73, 128, 164)
        "Shopping" -> Color.rgb(144, 105, 164)
        "Bills" -> Color.rgb(195, 155, 66)
        "Health" -> Color.rgb(75, 145, 116)
        "Entertainment" -> Color.rgb(186, 105, 119)
        "Home Utilities" -> Color.rgb(86, 134, 130)
        else -> green
    }

    private fun tint(color: Int): Int = Color.rgb(
        (Color.red(color) * 0.13 + 255 * 0.87).toInt(),
        (Color.green(color) * 0.13 + 255 * 0.87).toInt(),
        (Color.blue(color) * 0.13 + 255 * 0.87).toInt()
    )

    private fun categoryMark(category: String): String = when (category) {
        "Food" -> "F"
        "Transport" -> "T"
        "Shopping" -> "S"
        "Bills" -> "B"
        "Health" -> "H"
        "Entertainment" -> "E"
        "Home Utilities" -> "U"
        else -> "•"
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.getDefault(), "%,.2f", amount)
    private fun dp(activity: Activity, value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()
}
