package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GroupActivityLogActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_GROUP_NAME = "group_name"
    }

    private enum class FilterMode { ALL, ADDED, EDITED }

    private data class ActivityEntry(
        val key: String,
        val isEdited: Boolean,
        val actorName: String?,
        val timestampMillis: Long,
        val expenseDate: String,
        val category: String,
        val subcategory: String?,
        val note: String,
        val totalAmount: Double,
        val typeTag: String?,
        val editCount: Int,
        val editChanges: List<String>,
        val items: List<Expense>
    )

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId: String = ""
    private var groupName: String = ""
    private var currentGroup: ExpenseGroup? = null
    private var members: List<GroupMember> = emptyList()
    private var families: List<GroupFamily> = emptyList()
    private var allEntries: List<ActivityEntry> = emptyList()
    private var filterMode: FilterMode = FilterMode.ALL

    private lateinit var subtitleText: TextView
    private lateinit var accessButton: TextView
    private lateinit var chipAll: TextView
    private lateinit var chipAdded: TextView
    private lateinit var chipEdited: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var summaryCountText: TextView

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val greenBg get() = themePalette.primaryLight
    private val amberText get() = themePalette.amberText
    private val amberBg get() = themePalette.amberBg
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
        themePalette = AppTheme.load(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        if (groupId.isBlank()) {
            finish()
            return
        }
        repository = FirestoreExpenseRepository(this)
        AppTheme.applySystemBars(this, themePalette)
        createScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::themePalette.isInitialized && AppTheme.syncOrRecreate(this, themePalette.signature)) return
        loadActivity()
    }

    private fun createScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val pinnedHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val headerInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }
        val headerDivider = View(this).apply {
            setBackgroundColor(line)
            alpha = 0f
        }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(32))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            headerInner.setPadding(
                dp(20) + insets.left,
                dp(16) + insets.top,
                dp(20) + insets.right,
                dp(12)
            )
            content.setPadding(
                dp(20) + insets.left,
                dp(8),
                dp(20) + insets.right,
                dp(32) + insets.bottom
            )
            windowInsets
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable("M15,6L9,12L15,18", ink))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(11), dp(11), dp(11), dp(11))
                background = rounded(themePalette.surface, 20, line)
                contentDescription = "Back to group"
                isClickable = true
                isFocusable = true
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(label("Activity", 20f, ink, true).apply { letterSpacing = -0.02f })
        subtitleText = label(groupName.ifBlank { "Expense log" }, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleCol.addView(subtitleText)
        topRow.addView(
            titleCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(8)
            }
        )
        accessButton = TextView(this).apply {
            text = "Access"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            gravity = Gravity.CENTER
            background = rounded(greenBg, 14, themePalette.primaryBorder)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            contentDescription = "Choose who can see activity"
            setOnClickListener { showAccessDialog() }
        }
        topRow.addView(
            accessButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
            )
        )
        headerInner.addView(topRow)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chipAll = filterChip("All") { setFilter(FilterMode.ALL) }
        chipAdded = filterChip("Added") { setFilter(FilterMode.ADDED) }
        chipEdited = filterChip("Edited") { setFilter(FilterMode.EDITED) }
        filterRow.addView(chipAll, chipParams(endMargin = 8))
        filterRow.addView(chipAdded, chipParams(endMargin = 8))
        filterRow.addView(chipEdited, chipParams(endMargin = 0))
        headerInner.addView(filterRow, margins(top = 12))

        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        summaryCountText = label("", 12.5f, muted, false)
        content.addView(summaryCountText, margins(bottom = 12))

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listContainer)

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        updateChipStyles()
    }

    private fun loadActivity() {
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    Toast.makeText(this, "This group no longer exists.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                if (!ExpenseRowUi.canViewActivity(details.group)) {
                    Toast.makeText(this, "You don't have access to view activity.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                currentGroup = details.group
                groupName = details.group.name
                members = details.members
                families = details.families
                val isOwner = ExpenseRowUi.isGroupOwner(details.group)
                accessButton.visibility = if (isOwner) View.VISIBLE else View.GONE
                val sharedCount = details.group.activityViewerEmails.count { viewerEmail ->
                    details.members.any {
                        it.email?.equals(viewerEmail, ignoreCase = true) == true &&
                            it.userUid != details.group.ownerUid &&
                            it.id != details.group.ownerUid
                    }
                }
                subtitleText.text = when {
                    isOwner && sharedCount > 0 -> "$groupName · Shared with $sharedCount"
                    isOwner -> "$groupName · Only you"
                    else -> "$groupName · Shared by owner"
                }

                allEntries = buildActivityEntries(details.expenses)
                renderList()
            }.onFailure { error ->
                Log.w("GroupActivityLog", "Failed to load activity", error)
                Toast.makeText(this, "Couldn't load activity.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showAccessDialog() {
        val group = currentGroup ?: return
        if (!ExpenseRowUi.isGroupOwner(group)) return
        val currentUserEmail = FirebaseAuth.getInstance().currentUser?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val eligibleMembers = members
            .filter { member ->
                val email = member.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
                email.isNotBlank() &&
                    email != currentUserEmail &&
                    member.userUid != group.ownerUid &&
                    member.id != group.ownerUid
            }
            .distinctBy { it.email!!.trim().lowercase(Locale.ROOT) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

        if (eligibleMembers.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Who can see activity")
                .setMessage("Add group members with an email address first so you can share activity access with them.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val currentViewers = group.activityViewerEmails.map { it.lowercase(Locale.ROOT) }.toSet()
        val labels = eligibleMembers.map { it.name }.toTypedArray()
        val checked = BooleanArray(eligibleMembers.size) { index ->
            eligibleMembers[index].email!!.trim().lowercase(Locale.ROOT) in currentViewers
        }

        AlertDialog.Builder(this)
            .setTitle("Who can see activity")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val selectedEmails = eligibleMembers.indices
                    .filter { checked[it] }
                    .map { eligibleMembers[it].email!!.trim().lowercase(Locale.ROOT) }
                accessButton.isEnabled = false
                repository.updateActivityViewers(groupId, selectedEmails) { result ->
                    if (isFinishing || isDestroyed) return@updateActivityViewers
                    accessButton.isEnabled = true
                    result.onSuccess {
                        Toast.makeText(this, "Activity access updated", Toast.LENGTH_SHORT).show()
                        loadActivity()
                    }.onFailure { error ->
                        Log.w("GroupActivityLog", "Failed to update activity viewers", error)
                        Toast.makeText(this, "Couldn't update activity access.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun buildActivityEntries(expenses: List<Expense>): List<ActivityEntry> {
        val grouped = ExpenseRowUi.groupExpensesForDisplay(expenses)
        val entries = mutableListOf<ActivityEntry>()

        grouped.forEach { items ->
            val first = items.first()
            val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
            val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
            val totalAmount = if (isShared) items.sumOf { it.amount } else first.amount
            val subcategory = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
            val note = items.firstNotNullOfOrNull { it.note.takeIf { n -> n.isNotBlank() } }.orEmpty()
            val typeTag = when {
                isShared -> "Shared"
                isSplit -> "Split"
                else -> null
            }
            val keyBase = first.splitId?.takeIf { it.isNotBlank() } ?: first.id

            val creator = items
                .filter { !it.createdByUid.isNullOrBlank() || !it.createdByName.isNullOrBlank() }
                .minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
                ?: items.minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
                ?: first

            if (!ExpenseRowUi.isAddedActivityHidden(items)) {
                val addedTime = creator.createdAtMillis
                val addedActor = ExpenseRowUi.resolveAuditActorName(members, creator.createdByUid, creator.createdByName)
                entries += ActivityEntry(
                    key = "add:$keyBase",
                    isEdited = false,
                    actorName = addedActor,
                    timestampMillis = addedTime,
                    expenseDate = first.date,
                    category = first.category,
                    subcategory = subcategory,
                    note = note,
                    totalAmount = totalAmount,
                    typeTag = typeTag,
                    editCount = 0,
                    editChanges = emptyList(),
                    items = items
                )
            }

            val editHistory = ExpenseRowUi.extractEditHistory(items)
            val maxEditCount = items.maxOf { it.editCount }.coerceAtLeast(editHistory.size)
            editHistory.forEachIndexed { revIdx, rev ->
                val editedActor = ExpenseRowUi.resolveAuditActorName(members, rev.actorUid, rev.actorName)
                entries += ActivityEntry(
                    key = "edit:$keyBase:${rev.timestampMillis}:$revIdx",
                    isEdited = true,
                    actorName = editedActor,
                    timestampMillis = rev.timestampMillis,
                    expenseDate = first.date,
                    category = first.category,
                    subcategory = subcategory,
                    note = note,
                    totalAmount = totalAmount,
                    typeTag = typeTag,
                    editCount = (maxEditCount - revIdx).coerceAtLeast(1),
                    editChanges = rev.changes,
                    items = items
                )
            }
        }

        return entries.sortedWith(
            compareByDescending<ActivityEntry> { it.timestampMillis }
                .thenByDescending { it.isEdited }
                .thenByDescending { it.expenseDate }
        )
    }

    private fun setFilter(mode: FilterMode) {
        filterMode = mode
        updateChipStyles()
        renderList()
    }

    private fun updateChipStyles() {
        fun style(chip: TextView, selected: Boolean) {
            chip.setTextColor(if (selected) Color.WHITE else ink)
            chip.background = rounded(
                if (selected) green else themePalette.surface,
                20,
                if (selected) null else line
            )
        }
        style(chipAll, filterMode == FilterMode.ALL)
        style(chipAdded, filterMode == FilterMode.ADDED)
        style(chipEdited, filterMode == FilterMode.EDITED)
    }

    private fun renderList() {
        val visible = when (filterMode) {
            FilterMode.ALL -> allEntries
            FilterMode.ADDED -> allEntries.filter { !it.isEdited }
            FilterMode.EDITED -> allEntries.filter { it.isEdited }
        }
        val addedCount = allEntries.count { !it.isEdited }
        val editedCount = allEntries.count { it.isEdited }
        summaryCountText.text = "$addedCount added · $editedCount edited"

        listContainer.removeAllViews()
        if (visible.isEmpty()) {
            val emptyCard = card().apply {
                gravity = Gravity.CENTER
                addView(
                    label(
                        if (filterMode == FilterMode.EDITED) "No edited expenses yet" else "No activity yet",
                        15f, ink, true
                    ).apply { gravity = Gravity.CENTER }
                )
                addView(
                    label(
                        if (filterMode == FilterMode.EDITED) {
                            "When someone edits an expense, it will appear here."
                        } else {
                            "New and edited expenses in this group will appear here."
                        },
                        13f, muted, false
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    }
                )
            }
            listContainer.addView(emptyCard)
            return
        }

        val timeFmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())

        visible.forEachIndexed { idx, entry ->
            val row = card().apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val first = entry.items.firstOrNull() ?: return@setOnClickListener
                    val isShared = entry.items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
                    val intent = Intent(this@GroupActivityLogActivity, ExpenseHistoryActivity::class.java)
                        .putExtra(ExpenseHistoryActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(ExpenseHistoryActivity.EXTRA_GROUP_NAME, currentGroup?.name.orEmpty())
                    if (isShared && !first.splitId.isNullOrBlank()) {
                        intent.putExtra(ExpenseHistoryActivity.EXTRA_SPLIT_ID, first.splitId)
                    } else {
                        intent.putExtra(ExpenseHistoryActivity.EXTRA_EXPENSE_ID, first.id)
                    }
                    startActivity(intent)
                }
            }

            val topMeta = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badge = TextView(this).apply {
                text = if (entry.isEdited) "EDITED" else "ADDED"
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (entry.isEdited) amberText else accent)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = rounded(if (entry.isEdited) amberBg else greenBg, 6)
            }
            topMeta.addView(badge)

            if (entry.isEdited && entry.editCount > 1) {
                topMeta.addView(
                    label(" · Edit #${entry.editCount}", 11f, muted, false)
                )
            }
            if (!entry.typeTag.isNullOrBlank()) {
                topMeta.addView(
                    TextView(this).apply {
                        text = entry.typeTag
                        textSize = 10f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(muted)
                        setPadding(dp(7), dp(2), dp(7), dp(2))
                        background = rounded(themePalette.surfaceMuted, 6)
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dp(6) }
                )
            }

            val spacer = View(this)
            topMeta.addView(spacer, LinearLayout.LayoutParams(0, 0, 1f))
            val whenText = if (entry.timestampMillis > 0L) {
                timeFmt.format(Date(entry.timestampMillis))
            } else {
                ExpenseDateTime.formatForRow(entry.expenseDate)
            }
            topMeta.addView(label(whenText, 11f, muted, false))
            row.addView(topMeta, margins(bottom = 8))

            val bodyRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val iconPath = if (entry.isEdited) {
                "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"
            } else {
                "M12,5V19M5,12H19"
            }
            val iconTint = if (entry.isEdited) amberText else accent
            val iconBg = if (entry.isEdited) amberBg else greenBg
            bodyRow.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(iconPath, iconTint))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(9), dp(9), dp(9), dp(9))
                    background = rounded(iconBg, 11)
                },
                LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) }
            )

            val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val actionVerb = if (entry.isEdited) "edited" else "added"
            val categoryChange = if (entry.isEdited) {
                entry.editChanges
                    .firstOrNull { it.startsWith("Category: ") }
                    ?.removePrefix("Category: ")
                    ?.trim()
            } else null
            val subcategoryChange = if (entry.isEdited) {
                entry.editChanges
                    .firstOrNull { it.startsWith("Sub-category: ") }
                    ?.removePrefix("Sub-category: ")
                    ?.trim()
            } else null
            val displayCategory = categoryChange?.takeIf { it.isNotBlank() } ?: entry.category
            val titleLine = if (!entry.actorName.isNullOrBlank()) {
                "${entry.actorName} $actionVerb $displayCategory"
            } else if (entry.isEdited) {
                "$displayCategory (edited)"
            } else {
                displayCategory
            }
            textCol.addView(label(titleLine, 14f, ink, true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
            val subParts = mutableListOf<String>()
            if (!subcategoryChange.isNullOrBlank()) {
                subParts += subcategoryChange
            } else if (!entry.subcategory.isNullOrBlank()) {
                subParts += entry.subcategory
            }
            if (entry.note.isNotBlank()) subParts += entry.note
            if (entry.actorName.isNullOrBlank()) subParts += "Recorded before audit tracking"
            if (subParts.isNotEmpty()) {
                textCol.addView(
                    label(subParts.joinToString(" · "), 12f, muted, false).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(2), 0, 0)
                    }
                )
            }
            bodyRow.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            bodyRow.addView(
                label("₹${formatAmount(entry.totalAmount)}", 14.5f, ink, true).apply {
                    setPadding(dp(8), 0, 0, 0)
                }
            )
            row.addView(bodyRow)

            listContainer.addView(row, margins(bottom = if (idx == visible.lastIndex) 0 else 9))
        }
    }

    private fun filterChip(textValue: String, onClick: () -> Unit) = TextView(this).apply {
        text = textValue
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(15), dp(7), dp(15), dp(7))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun chipParams(endMargin: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { marginEnd = dp(endMargin) }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(themePalette.surface, 18, line)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.getDefault(), "%,.2f", amount)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
