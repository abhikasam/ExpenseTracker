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
import java.text.SimpleDateFormat
import java.util.Date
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

    fun sortMembersCurrentUserFirst(group: ExpenseGroup?, members: List<GroupMember>): List<GroupMember> =
        members.sortedByDescending { isCurrentUser(group, it) }

    fun sortFamilyBucketsCurrentUserFirst(
        group: ExpenseGroup?,
        buckets: List<MultiFamilyHelper.FamilyBucket>
    ): List<MultiFamilyHelper.FamilyBucket> =
        buckets
            .map { bucket ->
                bucket.copy(members = sortMembersCurrentUserFirst(group, bucket.members))
            }
            .sortedByDescending { bucket -> bucket.members.any { isCurrentUser(group, it) } }

    fun paidByUidFor(group: ExpenseGroup?, payer: GroupMember): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return payer.userUid ?: user.uid.takeIf { isCurrentUser(group, payer) }
    }

    fun isGroupOwner(group: ExpenseGroup?): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        return group != null && !group.isPersonal && group.ownerUid == user.uid
    }

    fun canViewActivity(group: ExpenseGroup?): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        if (group == null || group.isPersonal) return false
        if (group.ownerUid == user.uid) return true
        val email = user.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return email.isNotBlank() && group.activityViewerEmails.any { it.equals(email, ignoreCase = true) }
    }

    fun resolveAuditActorName(
        members: List<GroupMember>,
        uid: String?,
        fallbackName: String?
    ): String? {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        if (!uid.isNullOrBlank() && uid == currentUid) return "You"
        if (!uid.isNullOrBlank()) {
            val matched = members.firstOrNull { it.userUid == uid || it.id == uid }
            if (matched != null && matched.name.isNotBlank()) return matched.name
        }
        return fallbackName?.takeIf { it.isNotBlank() }
    }

    fun buildAuditSummaryLine(
        group: ExpenseGroup?,
        members: List<GroupMember>,
        items: List<Expense>
    ): String? {
        if (!canViewActivity(group) || items.isEmpty()) return null
        val creator = items
            .filter { !it.createdByUid.isNullOrBlank() || !it.createdByName.isNullOrBlank() }
            .minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
        val editor = items
            .filter { it.wasEdited && (!it.updatedByUid.isNullOrBlank() || !it.updatedByName.isNullOrBlank()) }
            .maxByOrNull { it.updatedAtMillis }
        val addedBy = creator?.let { resolveAuditActorName(members, it.createdByUid, it.createdByName) }
        val editedBy = editor?.let { resolveAuditActorName(members, it.updatedByUid, it.updatedByName) }
        return when {
            addedBy != null && editedBy != null -> "Added by $addedBy · Edited by $editedBy"
            editedBy != null -> "Edited by $editedBy"
            addedBy != null -> "Added by $addedBy"
            else -> null
        }
    }

    fun buildAuditDetailText(
        group: ExpenseGroup?,
        members: List<GroupMember>,
        items: List<Expense>
    ): String? {
        if (!canViewActivity(group) || items.isEmpty()) return null
        val timeFmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        val lines = mutableListOf<String>()
        val creator = items
            .filter { !it.createdByUid.isNullOrBlank() || !it.createdByName.isNullOrBlank() }
            .minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
        creator?.let {
            val name = resolveAuditActorName(members, it.createdByUid, it.createdByName) ?: return@let
            val whenText = if (it.createdAtMillis > 0L) " · ${timeFmt.format(Date(it.createdAtMillis))}" else ""
            lines += "Added by $name$whenText"
        }
        val editor = items
            .filter { it.wasEdited && (!it.updatedByUid.isNullOrBlank() || !it.updatedByName.isNullOrBlank()) }
            .maxByOrNull { it.updatedAtMillis }
        editor?.let {
            val name = resolveAuditActorName(members, it.updatedByUid, it.updatedByName) ?: return@let
            val whenText = if (it.updatedAtMillis > 0L) " · ${timeFmt.format(Date(it.updatedAtMillis))}" else ""
            lines += "Edited by $name$whenText"
            it.lastEditChanges.forEach { change -> lines += "• $change" }
        }
        return if (lines.isEmpty()) null else lines.joinToString("\n")
    }

    fun buildEditDiffLines(
        oldItems: List<Expense>,
        newAmount: Double,
        newCategory: String,
        newSubcategory: String?,
        newNote: String,
        newDate: String,
        newType: String,
        newPayers: List<SplitShare>,
        newShares: List<SplitShare>,
        rawMemberNames: Map<String, String>,
        newPaymentMethod: String? = null
    ): List<String> {
        if (oldItems.isEmpty()) return emptyList()
        val first = oldItems.first()
        val oldIsShared = oldItems.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val oldType = if (oldIsShared) EXPENSE_TYPE_SHARED else first.resolvedType
        val oldAmount = if (oldIsShared) oldItems.sumOf { it.amount } else first.amount
        val oldCategory = first.category
        val oldSubcategory = oldItems.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
        val oldNote = oldItems.firstNotNullOfOrNull { it.note.takeIf { n -> n.isNotBlank() } }.orEmpty()
        val oldDate = first.date

        val oldPayersMap = if (oldIsShared) {
            oldItems.groupBy { it.paidByMemberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        } else {
            first.resolvedPayers.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        }.filterValues { it > 0.009 }
        val newPayersMap = newPayers
            .groupBy { it.memberId }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .filterValues { it > 0.009 }

        val oldSharesMap = if (oldType == EXPENSE_TYPE_SPLIT) {
            first.splitShares.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
                .filterValues { it > 0.009 }
        } else {
            emptyMap()
        }
        val newSharesMap = if (newType == EXPENSE_TYPE_SPLIT) {
            newShares.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
                .filterValues { it > 0.009 }
        } else {
            emptyMap()
        }

        fun typeLabel(t: String): String = when (t) {
            EXPENSE_TYPE_SPLIT -> "Split"
            EXPENSE_TYPE_SHARED -> "Shared"
            else -> "Individual"
        }

        fun mapsEqual(a: Map<String, Double>, b: Map<String, Double>): Boolean {
            if (a.keys != b.keys) return false
            return a.all { (k, v) -> kotlin.math.abs(v - (b[k] ?: 0.0)) <= 0.01 }
        }

        fun formatMap(m: Map<String, Double>): String {
            if (m.isEmpty()) return "None"
            return m.entries
                .sortedBy { (rawMemberNames[it.key] ?: it.key).lowercase(Locale.ROOT) }
                .joinToString(", ") { (id, amt) ->
                    "${rawMemberNames[id] ?: "Unknown"} ₹${formatAmount(amt)}"
                }
        }

        val diffs = mutableListOf<String>()
        if (kotlin.math.abs(oldAmount - newAmount) > 0.009) {
            diffs += "Amount: ₹${formatAmount(oldAmount)} → ₹${formatAmount(newAmount)}"
        }
        if (oldCategory.trim() != newCategory.trim()) {
            diffs += "Category: ${oldCategory.trim()} → ${newCategory.trim()}"
        }
        val cleanNewSub = newSubcategory?.takeIf { it.isNotBlank() }
        if (oldSubcategory != cleanNewSub) {
            diffs += "Sub-category: ${oldSubcategory ?: "None"} → ${cleanNewSub ?: "None"}"
        }
        val cleanNewNote = newNote.trim()
        if (oldNote != cleanNewNote) {
            val oldNoteDisp = if (oldNote.isBlank()) "None" else "\"${oldNote.take(40)}\""
            val newNoteDisp = if (cleanNewNote.isBlank()) "None" else "\"${cleanNewNote.take(40)}\""
            diffs += "Note: $oldNoteDisp → $newNoteDisp"
        }
        if (oldDate != newDate) {
            diffs += "Date: ${ExpenseDateTime.formatForRow(oldDate)} → ${ExpenseDateTime.formatForRow(newDate)}"
        }
        val oldPaymentMethod = oldItems.firstNotNullOfOrNull { it.paymentMethod?.takeIf { p -> p.isNotBlank() } }
        val cleanNewPayment = newPaymentMethod?.trim()?.takeIf { it.isNotBlank() }
        if (!oldPaymentMethod.equals(cleanNewPayment, ignoreCase = true)) {
            diffs += "Payment: ${oldPaymentMethod ?: "None"} → ${cleanNewPayment ?: "None"}"
        }
        if (oldType != newType) {
            diffs += "Type: ${typeLabel(oldType)} → ${typeLabel(newType)}"
        }
        if (!mapsEqual(oldPayersMap, newPayersMap)) {
            diffs += "Paid by: ${formatMap(oldPayersMap)} → ${formatMap(newPayersMap)}"
        }
        if (!mapsEqual(oldSharesMap, newSharesMap)) {
            diffs += "Split among: ${formatMap(oldSharesMap)} → ${formatMap(newSharesMap)}"
        }
        return diffs
    }

    private fun buildDialogHeader(activity: Activity, title: String, auditDetail: String?): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 24), dp(activity, 18), dp(activity, 24), dp(activity, 8))
            addView(label(activity, title, 18f, ink, true))
            if (!auditDetail.isNullOrBlank()) {
                addView(
                    label(activity, auditDetail, 12f, muted, false).apply {
                        setPadding(0, dp(activity, 6), 0, 0)
                        setLineSpacing(dp(activity, 2).toFloat(), 1f)
                    }
                )
            }
        }

    fun buildFamilyNameByTargetId(
        group: ExpenseGroup?,
        members: List<GroupMember>,
        families: List<GroupFamily>
    ): Map<String, String>? {
        if (group?.isMultiFamily != true) return null
        val buckets = MultiFamilyHelper.buildFamilyBuckets(
            families = families,
            members = members,
            includeEmptyFamilies = true
        )
        return buildMap {
            buckets.forEach { bucket ->
                bucket.family?.let { put(MultiFamilyHelper.familyTargetId(it.id), it.name) }
                bucket.members.forEach { member -> put(member.id, bucket.name) }
            }
        }
    }

    fun buildTransactionRow(
        activity: Activity,
        items: List<Expense>,
        memberNames: Map<String, String>,
        focusMemberId: String? = null,
        showMemberTags: Boolean = true,
        auditSummary: String? = null,
        targetFamilyNames: Map<String, String>? = null,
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
                val otherTags = if (targetFamilyNames != null) {
                    val paidByFamilyTargetNames = payerIds
                        .filter { MultiFamilyHelper.isFamilyTargetId(it) }
                        .mapNotNull { targetFamilyNames[it] }
                        .toSet()
                    first.splitShares
                        .map { targetFamilyNames[it.memberId] ?: memberNames[it.memberId] ?: "Unknown" }
                        .filter { it !in paidByFamilyTargetNames }
                        .distinct()
                } else {
                    first.splitShares
                        .map { it.memberId }
                        .filter { it !in payerIds }
                        .distinct()
                        .map { id -> memberNames[id] ?: "Unknown" }
                }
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
        val isSettlementRow = first.isSettlement
        val badgeColor = if (isSettlementRow) green else categoryColor(first.category)
        val subcategory = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
        val subcategoryItem = if (isSettlementRow) null else ExpenseSubcategories.findItem(first.category, subcategory)
        if (isSettlementRow) {
            val method = first.note.takeIf { it.startsWith("Paid via ") }?.removePrefix("Paid via ")?.trim()
            if (!method.isNullOrBlank()) {
                row.addView(ImageView(activity).apply {
                    setImageDrawable(SettleUpActivity.paymentBadgeDrawable(method))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
                }, LinearLayout.LayoutParams(dp(activity, 42), dp(activity, 42)))
            } else {
                row.addView(ImageView(activity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable("M20,6L9,17L4,12", green))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10))
                    background = rounded(activity, Color.rgb(231, 240, 234), 13)
                }, LinearLayout.LayoutParams(dp(activity, 42), dp(activity, 42)))
            }
        } else if (subcategoryItem != null) {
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
        val titleText = when {
            isSettlementRow -> "Settlement"
            !subcategory.isNullOrBlank() -> "${first.category} · $subcategory"
            else -> first.category
        }
        details.addView(label(activity, titleText, 15f, if (isSettlementRow) green else ink, true))
        if (isSettlementRow) {
            val fromName = memberNames[first.resolvedPayers.firstOrNull()?.memberId] ?: "Unknown"
            val toName = memberNames[first.splitShares.firstOrNull()?.memberId] ?: "Unknown"
            val method = first.note.takeIf { it.startsWith("Paid via ") }?.removePrefix("Paid via ")?.trim()
            val subtitle = if (!method.isNullOrBlank()) "$fromName → $toName · $method" else "$fromName → $toName"
            details.addView(label(activity, subtitle, 11.5f, muted, false))
        }

        val expensePaymentMethod = if (!isSettlementRow) {
            items.firstNotNullOfOrNull { it.paymentMethod?.takeIf { p -> p.isNotBlank() } }
        } else null
        if ((!isSettlementRow && showMemberTags && memberTags.isNotEmpty()) || !expensePaymentMethod.isNullOrBlank()) {
            val tagsContainer = createTagWrapLayout(activity).apply {
                setPadding(0, dp(activity, 5), 0, 0)
            }
            if (showMemberTags) {
                memberTags.forEach { memberName ->
                    tagsContainer.addView(
                        tagView(activity, memberName, Color.rgb(138, 90, 43), Color.rgb(244, 236, 226))
                    )
                }
            }
            if (!expensePaymentMethod.isNullOrBlank()) {
                tagsContainer.addView(
                    ImageView(activity).apply {
                        setImageDrawable(SettleUpActivity.paymentBadgeDrawable(expensePaymentMethod))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = expensePaymentMethod
                        layoutParams = ViewGroup.LayoutParams(dp(activity, 24), dp(activity, 24))
                    }
                )
            }
            details.addView(
                tagsContainer,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        if (!auditSummary.isNullOrBlank()) {
            details.addView(
                label(activity, auditSummary, 10.5f, muted, false).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(activity, 4), 0, 0)
                }
            )
        }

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
        members: List<GroupMember> = emptyList(),
        onChanged: () -> Unit
    ) {
        val first = items.first()
        val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
        val groupName = group?.name.orEmpty()
        val auditDetail = buildAuditDetailText(group, members, items)
        if (isShared) {
            val total = items.sumOf { it.amount }
            val splitId = first.splitId
            AlertDialog.Builder(activity)
                .setCustomTitle(buildDialogHeader(activity, "${first.category} (Shared · ₹${formatAmount(total)})", auditDetail))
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
        } else if (items.first().isSettlement) {
            val expense = items.first()
            val fromName = memberNames[expense.resolvedPayers.firstOrNull()?.memberId] ?: "Unknown"
            val toName = memberNames[expense.splitShares.firstOrNull()?.memberId] ?: "Unknown"
            val detail = buildString {
                append("$fromName paid $toName · ₹${formatAmount(expense.amount)}")
                if (expense.note.isNotBlank()) append("\n${expense.note}")
                if (!auditDetail.isNullOrBlank()) append("\n$auditDetail")
            }
            AlertDialog.Builder(activity)
                .setCustomTitle(buildDialogHeader(activity, "Settlement", detail))
                .setItems(arrayOf("Delete settlement")) { _, _ ->
                    AlertDialog.Builder(activity)
                        .setMessage("Delete this settlement? Balances will revert.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            repository.deleteExpense(groupId, expense.id) { result ->
                                if (activity.isFinishing || activity.isDestroyed) return@deleteExpense
                                result.onSuccess { onChanged() }
                                    .onFailure { error ->
                                        Log.w("ExpenseRowUi", "Delete settlement failed", error)
                                        Toast.makeText(activity, "Couldn't delete settlement.", Toast.LENGTH_LONG).show()
                                    }
                            }
                        }
                        .show()
                }
                .show()
        } else {
            val expense = items.first()
            val title = if (isSplit) "${expense.category} (Split · ₹${formatAmount(expense.amount)})" else expense.category
            AlertDialog.Builder(activity)
                .setCustomTitle(buildDialogHeader(activity, title, auditDetail))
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
                val lines = mutableListOf<Pair<Int, MutableList<android.view.View>>>()
                var currentLine = mutableListOf<android.view.View>()
                var currentWidth = 0
                var currentHeight = 0
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    val cw = child.measuredWidth
                    val ch = child.measuredHeight
                    if (currentLine.isNotEmpty() && maxWidth > 0 && currentWidth + horizontalGap + cw > maxWidth) {
                        lines += currentHeight to currentLine
                        currentLine = mutableListOf(child)
                        currentWidth = cw
                        currentHeight = ch
                    } else {
                        if (currentLine.isNotEmpty()) currentWidth += horizontalGap
                        currentLine += child
                        currentWidth += cw
                        currentHeight = maxOf(currentHeight, ch)
                    }
                }
                if (currentLine.isNotEmpty()) lines += currentHeight to currentLine

                var y = paddingTop
                lines.forEach { (lineHeight, views) ->
                    var x = paddingLeft
                    views.forEach { child ->
                        val cw = child.measuredWidth
                        val ch = child.measuredHeight
                        val top = y + (lineHeight - ch) / 2
                        child.layout(x, top, x + cw, top + ch)
                        x += cw + horizontalGap
                    }
                    y += lineHeight + verticalGap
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
