package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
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

class ExpenseHistoryActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_GROUP_NAME = "group_name"
        const val EXTRA_EXPENSE_ID = "expense_id"
        const val EXTRA_SPLIT_ID = "split_id"

        private const val ICON_BACK = "M15,6L9,12L15,18"
        private const val ICON_EDIT = "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"
        private const val ICON_TRASH = "M4,7H20M9,7V4H15V7M6,7L7,20H17L18,7M10,11V17M14,11V17"
        private const val ICON_PLUS = "M12,5V19M5,12H19"
        private val MEMBER_AMOUNT_REGEX = Regex("^(.+?)\\s+₹([\\d,]+(?:\\.\\d{1,2})?)$")
    }

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId: String = ""
    private var groupName: String = ""
    private var expenseId: String? = null
    private var splitId: String? = null

    private var currentGroup: ExpenseGroup? = null
    private var members: List<GroupMember> = emptyList()
    private var families: List<GroupFamily> = emptyList()
    private var currentItems: List<Expense> = emptyList()

    private lateinit var subtitleText: TextView
    private lateinit var bodyContainer: LinearLayout

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val greenBg get() = themePalette.primaryLight
    private val amberText get() = themePalette.amberText
    private val amberBg get() = themePalette.amberBg
    private val amberBorder get() = themePalette.amberBorder
    private val dangerRed get() = themePalette.dangerText
    private val dangerBg get() = themePalette.dangerBg
    private val dangerBorder get() = themePalette.dangerBorder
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
        expenseId = intent.getStringExtra(EXTRA_EXPENSE_ID)?.takeIf { it.isNotBlank() }
        splitId = intent.getStringExtra(EXTRA_SPLIT_ID)?.takeIf { it.isNotBlank() }
        if (groupId.isBlank() || (expenseId == null && splitId == null)) {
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
        loadExpenseHistory()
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
            setPadding(dp(20), dp(8), dp(20), dp(36))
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
                dp(36) + insets.bottom
            )
            windowInsets
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_BACK, ink))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(11), dp(11), dp(11), dp(11))
                background = rounded(themePalette.surface, 20, line)
                contentDescription = "Back"
                isClickable = true
                isFocusable = true
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )
        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        titleStack.addView(label("Expense history", 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        subtitleText = label(groupName.ifBlank { "Group" }, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleStack.addView(subtitleText)
        topRow.addView(titleStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        bodyContainer.addView(
            card().apply {
                gravity = Gravity.CENTER
                addView(label("Loading history…", 13.5f, muted, false))
            }
        )
        content.addView(bodyContainer, matchWrap())

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun loadExpenseHistory() {
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    renderMissingState()
                    return@onSuccess
                }
                currentGroup = details.group
                members = details.members
                families = details.families
                groupName = details.group.name
                subtitleText.text = details.group.name

                val matched = when {
                    !splitId.isNullOrBlank() -> details.expenses.filter { it.splitId == splitId }
                    !expenseId.isNullOrBlank() -> details.expenses.filter { it.id == expenseId }
                    else -> emptyList()
                }
                if (matched.isEmpty()) {
                    renderMissingState()
                    return@onSuccess
                }
                currentItems = matched
                renderContent(matched)
            }.onFailure { error ->
                Log.w("ExpenseHistory", "Failed to load expense history", error)
                bodyContainer.removeAllViews()
                bodyContainer.addView(
                    card().apply {
                        gravity = Gravity.CENTER
                        addView(label("Couldn't load expense history.", 14f, dangerRed, true))
                    }
                )
            }
        }
    }

    private fun renderMissingState() {
        bodyContainer.removeAllViews()
        bodyContainer.addView(
            card().apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(28), dp(20), dp(28))
                addView(label("Expense not found", 16f, ink, true))
                addView(
                    label("It may have been deleted.", 13f, muted, false).apply {
                        setPadding(0, dp(4), 0, dp(16))
                    }
                )
                addView(
                    TextView(this@ExpenseHistoryActivity).apply {
                        text = "Go back"
                        textSize = 13.5f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        setPadding(dp(18), dp(10), dp(18), dp(10))
                        background = rounded(green, 12)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { finish() }
                    }
                )
            }
        )
    }

    private fun renderContent(items: List<Expense>) {
        bodyContainer.removeAllViews()
        val first = items.first()
        val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
        val isSettlement = first.isSettlement
        val totalAmount = if (isShared) items.sumOf { it.amount } else first.amount
        val subcategory = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
        val note = items.firstNotNullOfOrNull { it.note.takeIf { n -> n.isNotBlank() } }.orEmpty()
        val paymentMethod = items.firstNotNullOfOrNull { it.paymentMethod?.takeIf { p -> p.isNotBlank() } }
        val memberNamesMap = buildMap {
            members.forEach { m -> put(m.id, ExpenseRowUi.displayMemberName(currentGroup, m)) }
            families.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }
        val typeLabel = when {
            isSettlement -> "Settlement"
            isShared -> "Shared"
            isSplit -> "Split"
            else -> "Solo"
        }

        // Summary Card
        val summaryCard = card()
        val topBadges = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBadges.addView(
            pill(typeLabel, accent, greenBg, themePalette.primaryBorder)
        )
        if (!paymentMethod.isNullOrBlank()) {
            val pmWrap = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(7), dp(3), dp(9), dp(3))
                background = rounded(canvas, 10, line)
                addView(
                    ImageView(this@ExpenseHistoryActivity).apply {
                        setImageDrawable(SettleUpActivity.paymentBadgeDrawable(paymentMethod))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(5) }
                )
                addView(label(paymentMethod, 11f, ink, true))
            }
            topBadges.addView(
                pmWrap,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(8)
                }
            )
        }
        topBadges.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        topBadges.addView(label(ExpenseDateTime.formatForRow(first.date), 11.5f, muted, false))
        summaryCard.addView(topBadges, margins(bottom = 12))

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val matchedSub = if (!isSettlement) ExpenseSubcategories.findItem(first.category, subcategory) else null
        if (matchedSub != null) {
            titleRow.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(matchedSub.pathData, accent))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(7), dp(7), dp(7), dp(7))
                    background = rounded(greenBg, 10)
                },
                LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
            )
        }
        val categoryStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val heading = if (isSettlement) "Settlement" else first.category
        categoryStack.addView(label(heading, 16.5f, ink, true))
        val subLine = listOfNotNull(
            subcategory?.takeIf { it.isNotBlank() },
            note.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (subLine.isNotBlank()) {
            categoryStack.addView(
                label(subLine, 11.5f, muted, false).apply {
                    setPadding(0, dp(1), 0, 0)
                }
            )
        }
        titleRow.addView(categoryStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(
            label("₹${formatAmount(totalAmount)}", 19.5f, ink, true).apply {
                letterSpacing = -0.02f
                setPadding(dp(10), 0, 0, 0)
            }
        )
        summaryCard.addView(titleRow)

        val payersMap = when {
            isSettlement -> emptyMap()
            isShared -> items.groupBy { it.paidByMemberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
            else -> first.resolvedPayers.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        }.filterValues { it > 0.009 }
        val sharesMap = if (!isSettlement && isSplit && first.splitShares.isNotEmpty()) {
            first.splitShares
                .groupBy { it.memberId }
                .mapValues { (_, list) -> list.sumOf { it.amount } }
                .filterValues { it > 0.009 }
        } else {
            emptyMap()
        }

        if (isSettlement || payersMap.isNotEmpty() || sharesMap.isNotEmpty()) {
            summaryCard.addView(
                View(this).apply { setBackgroundColor(line) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    topMargin = dp(11)
                    bottomMargin = dp(9)
                }
            )
            if (isSettlement) {
                val fromName = memberNamesMap[first.resolvedPayers.firstOrNull()?.memberId] ?: "Unknown"
                val toName = memberNamesMap[first.splitShares.firstOrNull()?.memberId] ?: "Unknown"
                val transferRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                transferRow.addView(
                    buildCompactMemberTile(fromName, "Paid", green, greenBg, green, themePalette.surface, themePalette.primaryBorder, strikethrough = false),
                    LinearLayout.LayoutParams(0, dp(48), 1f)
                )
                transferRow.addView(
                    label("→", 14f, muted, true).apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(8), 0, dp(8), 0)
                    }
                )
                transferRow.addView(
                    buildCompactMemberTile(toName, "Received", green, greenBg, green, themePalette.surface, themePalette.primaryBorder, strikethrough = false),
                    LinearLayout.LayoutParams(0, dp(48), 1f)
                )
                summaryCard.addView(transferRow)
            } else {
                if (payersMap.isNotEmpty()) {
                    summaryCard.addView(
                        buildMiniSectionHeader("PAID BY", "₹${formatCompactAmount(payersMap.values.sum())}", accent),
                        margins(bottom = 5)
                    )
                    populateCompactAmountGrid(summaryCard, payersMap, memberNamesMap)
                }
                if (sharesMap.isNotEmpty()) {
                    summaryCard.addView(
                        buildMiniSectionHeader("SPLIT AMONG", "₹${formatCompactAmount(sharesMap.values.sum())}", accent),
                        margins(top = if (payersMap.isNotEmpty()) 10 else 0, bottom = 5)
                    )
                    populateCompactAmountGrid(summaryCard, sharesMap, memberNamesMap)
                }
            }
        }
        bodyContainer.addView(summaryCard, margins(bottom = 12))

        // Action Buttons Row (Edit for all members + Delete expense for owner only)
        val canDelete = ExpenseRowUi.canDeleteExpense(currentGroup)
        if (!isSettlement || canDelete) {
            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            if (!isSettlement) {
                val editBtn = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = rounded(green, 14)
                    isClickable = true
                    isFocusable = true
                    addView(
                        ImageView(this@ExpenseHistoryActivity).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_EDIT, Color.WHITE))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) }
                    )
                    addView(label("Edit expense", 13.5f, Color.WHITE, true))
                    setOnClickListener { openEditExpense(items, isShared) }
                }
                actionsRow.addView(
                    editBtn,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (canDelete) marginEnd = dp(8)
                    }
                )
            }
            if (canDelete) {
                val deleteBtn = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = rounded(dangerBg, 14, dangerBorder)
                    isClickable = true
                    isFocusable = true
                    addView(
                        ImageView(this@ExpenseHistoryActivity).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_TRASH, dangerRed))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) }
                    )
                    addView(label(if (isSettlement) "Delete settlement" else "Delete expense", 13.5f, dangerRed, true))
                    setOnClickListener { confirmDeleteExpense(items, isShared, isSettlement) }
                }
                actionsRow.addView(
                    deleteBtn,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
            bodyContainer.addView(actionsRow, margins(bottom = 22))
        }

        // History Section Header
        val editHistory = ExpenseRowUi.extractEditHistory(items)
        val addedHidden = ExpenseRowUi.isAddedActivityHidden(items)
        val historyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        historyHeader.addView(
            label("HISTORY", 11.5f, muted, true).apply { letterSpacing = 0.08f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (canDelete && editHistory.isNotEmpty()) {
            historyHeader.addView(
                TextView(this).apply {
                    text = "Clear edits"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(dangerRed)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = rounded(dangerBg, 10, dangerBorder)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { confirmClearAllEditHistory(items, addedHidden) }
                }
            )
        }
        bodyContainer.addView(historyHeader, margins(bottom = 12))

        val timeFmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
        val maxEditCount = items.maxOf { it.editCount }.coerceAtLeast(editHistory.size)

        // Render each edit revision newest first
        editHistory.forEachIndexed { idx, revision ->
            val editNumber = (maxEditCount - idx).coerceAtLeast(1)
            val actor = ExpenseRowUi.resolveAuditActorName(members, revision.actorUid, revision.actorName)
            val whenText = if (revision.timestampMillis > 0L) {
                timeFmt.format(Date(revision.timestampMillis))
            } else {
                ""
            }
            val revCard = buildTimelineCard(
                isEdited = true,
                badgeText = if (maxEditCount > 1) "EDITED · #$editNumber" else "EDITED",
                actorText = if (!actor.isNullOrBlank()) "$actor edited this expense" else "Expense edited",
                whenText = whenText,
                changes = revision.changes,
                onDeleteActivity = if (canDelete) {
                    { confirmDeleteSingleActivity(items, editHistory, idx, addedHidden) }
                } else {
                    null
                }
            )
            bodyContainer.addView(revCard, margins(bottom = 10))
        }

        // Origin ADDED entry at the bottom (unless removed from activity)
        if (!addedHidden) {
            val creator = items
                .filter { !it.createdByUid.isNullOrBlank() || !it.createdByName.isNullOrBlank() }
                .minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
                ?: first
            val addedActor = ExpenseRowUi.resolveAuditActorName(members, creator.createdByUid, creator.createdByName)
            val addedWhen = if (creator.createdAtMillis > 0L) {
                timeFmt.format(Date(creator.createdAtMillis))
            } else {
                ExpenseDateTime.formatForRow(first.date)
            }
            val addedCard = buildTimelineCard(
                isEdited = false,
                badgeText = "ADDED",
                actorText = if (!addedActor.isNullOrBlank()) "$addedActor added this expense" else "Recorded before audit tracking",
                whenText = addedWhen,
                changes = emptyList(),
                onDeleteActivity = if (canDelete) {
                    { confirmDeleteAddedActivity(items, editHistory) }
                } else {
                    null
                }
            )
            bodyContainer.addView(addedCard)
        } else if (editHistory.isEmpty()) {
            bodyContainer.addView(
                card().apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(18), dp(22), dp(18), dp(22))
                    addView(label("No activity entries left", 13.5f, muted, false))
                }
            )
        }
    }

    private fun buildTimelineCard(
        isEdited: Boolean,
        badgeText: String,
        actorText: String,
        whenText: String,
        changes: List<String>,
        onDeleteActivity: (() -> Unit)?
    ): LinearLayout {
        val cardView = card().apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            ImageView(this).apply {
                setImageDrawable(
                    ExpenseSubcategories.iconDrawable(
                        if (isEdited) ICON_EDIT else ICON_PLUS,
                        if (isEdited) amberText else accent
                    )
                )
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(7), dp(7), dp(7), dp(7))
                background = rounded(if (isEdited) amberBg else greenBg, 10)
            },
            LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(10) }
        )
        val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val badgeLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        badgeLine.addView(
            pill(
                badgeText,
                if (isEdited) amberText else accent,
                if (isEdited) amberBg else greenBg,
                if (isEdited) amberBorder else themePalette.primaryBorder
            )
        )
        if (whenText.isNotBlank()) {
            badgeLine.addView(
                label(whenText, 11f, muted, false).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(dp(8), 0, 0, 0)
                }
            )
        }
        metaCol.addView(badgeLine)
        metaCol.addView(
            label(actorText, 13.5f, ink, true).apply {
                setPadding(0, dp(4), 0, 0)
            }
        )
        header.addView(metaCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (onDeleteActivity != null) {
            header.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_TRASH, dangerRed))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    background = rounded(dangerBg, 10, dangerBorder)
                    contentDescription = "Delete this activity"
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onDeleteActivity() }
                },
                LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(8) }
            )
        }
        cardView.addView(header)

        if (changes.isNotEmpty()) {
            val diffContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            renderStructuredDiffs(diffContainer, changes)
            cardView.addView(diffContainer, margins(top = 10))
        }
        return cardView
    }

    private fun buildMiniSectionHeader(title: String, rightText: String, rightColor: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                label(title, 9.5f, muted, true).apply { letterSpacing = 0.07f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (rightText.isNotBlank()) {
                addView(label(rightText, 10f, rightColor, true))
            }
        }

    private fun populateCompactAmountGrid(
        container: LinearLayout,
        amountById: Map<String, Double>,
        memberNamesMap: Map<String, String>
    ) {
        val group = currentGroup
        val isMultiFam = group?.isMultiFamily == true && families.isNotEmpty()
        if (isMultiFam) {
            val buckets = ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(
                group,
                MultiFamilyHelper.buildFamilyBuckets(families, members, includeEmptyFamilies = false)
            )
            val coveredIds = mutableSetOf<String>()
            val visibleGroups = mutableListOf<Pair<String, List<Pair<String, Double>>>>()
            buckets.forEach { bucket ->
                val entries = mutableListOf<Pair<String, Double>>()
                bucket.members.forEach { m ->
                    val amt = amountById[m.id] ?: return@forEach
                    coveredIds += m.id
                    entries += (memberNamesMap[m.id] ?: m.name) to amt
                }
                val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
                if (famTargetId != null) {
                    amountById[famTargetId]?.let { famAmt ->
                        coveredIds += famTargetId
                        entries += (memberNamesMap[famTargetId] ?: bucket.name) to famAmt
                    }
                }
                if (entries.isNotEmpty()) {
                    visibleGroups += bucket.name to entries
                }
            }
            val leftover = amountById.entries
                .filter { it.key !in coveredIds }
                .map { (memberNamesMap[it.key] ?: "Unknown") to it.value }
            if (leftover.isNotEmpty()) {
                visibleGroups += "Other" to leftover
            }
            visibleGroups.forEachIndexed { gIdx, (groupTitle, entries) ->
                val groupSum = entries.sumOf { it.second }
                container.addView(
                    LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(
                            label(groupTitle.uppercase(Locale.getDefault()), 9f, muted, true).apply {
                                letterSpacing = 0.06f
                            },
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        )
                        addView(label("₹${formatCompactAmount(groupSum)}", 9.5f, accent, true))
                    },
                    margins(top = if (gIdx == 0) 0 else 7, bottom = 4)
                )
                renderCompactAmountTileGrid(container, entries)
            }
        } else {
            val sortedMembers = ExpenseRowUi.sortMembersCurrentUserFirst(group, members)
            val ordered = mutableListOf<Pair<String, Double>>()
            val seen = mutableSetOf<String>()
            sortedMembers.forEach { m ->
                val amt = amountById[m.id] ?: return@forEach
                seen += m.id
                ordered += (memberNamesMap[m.id] ?: m.name) to amt
            }
            amountById.forEach { (id, amt) ->
                if (id !in seen) {
                    ordered += (memberNamesMap[id] ?: "Unknown") to amt
                }
            }
            renderCompactAmountTileGrid(container, ordered)
        }
    }

    private fun renderCompactAmountTileGrid(
        container: LinearLayout,
        entries: List<Pair<String, Double>>
    ) {
        val cols = 3
        val rows = entries.chunked(cols)
        rows.forEachIndexed { rowIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIdx in 0 until cols) {
                val item = rowItems.getOrNull(colIdx)
                val lp = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (colIdx > 0) marginStart = dp(2)
                    if (colIdx < cols - 1) marginEnd = dp(2)
                }
                if (item == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val (name, amt) = item
                row.addView(
                    buildCompactMemberTile(
                        name = name,
                        valueText = formatCompactAmount(amt),
                        nameColor = accent,
                        bgColor = greenBg,
                        borderColor = themePalette.primaryBorder,
                        valueBgColor = themePalette.surface,
                        valueBorderColor = themePalette.primaryBorder,
                        valueColor = ink,
                        strikethrough = false
                    ),
                    lp
                )
            }
            container.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 4 else 0))
        }
    }

    private data class DiffTileEntry(
        val name: String,
        val rawKey: String,
        val oldAmount: Double?,
        val newAmount: Double?
    )

    private fun renderStructuredDiffs(container: LinearLayout, changes: List<String>) {
        val rawNameToId = mutableMapOf<String, String>()
        val rawNameToDisplay = mutableMapOf<String, String>()
        members.forEach { m ->
            val display = ExpenseRowUi.displayMemberName(currentGroup, m)
            rawNameToId[m.name] = m.id
            rawNameToDisplay[m.name] = display
            rawNameToId[display] = m.id
            rawNameToDisplay[display] = display
        }
        families.forEach { f ->
            val tid = MultiFamilyHelper.familyTargetId(f.id)
            rawNameToId[f.name] = tid
            rawNameToDisplay[f.name] = f.name
        }

        changes.forEachIndexed { idx, rawLine ->
            val topMargin = if (idx == 0) 0 else 8
            val colonIdx = rawLine.indexOf(':')
            if (colonIdx > 0) {
                val field = rawLine.substring(0, colonIdx).trim()
                val payload = rawLine.substring(colonIdx + 1).trim()
                val arrowIdx = payload.indexOf(" → ")
                if ((field.equals("Paid by", ignoreCase = true) || field.equals("Split among", ignoreCase = true)) && arrowIdx >= 0) {
                    val oldMap = parseMemberAmountList(payload.substring(0, arrowIdx).trim())
                    val newMap = parseMemberAmountList(payload.substring(arrowIdx + 3).trim())
                    if (oldMap != null && newMap != null) {
                        val sectionBox = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(10), dp(8), dp(10), dp(8))
                            background = rounded(canvas, 11, line)
                        }
                        val allKeys = (oldMap.keys + newMap.keys).distinct()
                        val changedCount = allKeys.count { k ->
                            val o = oldMap[k]
                            val n = newMap[k]
                            o == null || n == null || kotlin.math.abs(o - n) > 0.009
                        }
                        val summaryTag = if (changedCount == 1) "1 updated" else "$changedCount updated"
                        sectionBox.addView(
                            buildMiniSectionHeader(field.uppercase(Locale.getDefault()), summaryTag, amberText),
                            margins(bottom = 6)
                        )
                        val diffEntries = allKeys.map { rawKey ->
                            DiffTileEntry(
                                name = rawNameToDisplay[rawKey] ?: rawKey,
                                rawKey = rawKey,
                                oldAmount = oldMap[rawKey],
                                newAmount = newMap[rawKey]
                            )
                        }
                        populateCompactDiffGrid(sectionBox, diffEntries, rawNameToId)
                        container.addView(sectionBox, margins(top = topMargin))
                        return@forEachIndexed
                    }
                } else if (arrowIdx >= 0) {
                    val oldVal = payload.substring(0, arrowIdx).trim()
                    val newVal = payload.substring(arrowIdx + 3).trim()
                    val rowBox = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(7), dp(10), dp(7))
                        background = rounded(canvas, 10, line)
                        addView(
                            label(field.uppercase(Locale.getDefault()), 9.5f, muted, true).apply {
                                letterSpacing = 0.06f
                                setPadding(0, 0, dp(8), 0)
                            }
                        )
                        val stackVertically = oldVal.length + newVal.length > 24
                        val valuesWrap = LinearLayout(this@ExpenseHistoryActivity).apply {
                            orientation = if (stackVertically) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                            gravity = if (stackVertically) Gravity.END else (Gravity.END or Gravity.CENTER_VERTICAL)
                            if (stackVertically) {
                                addView(
                                    label(oldVal, 10f, muted, false).apply {
                                        paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                                        gravity = Gravity.END
                                    },
                                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                        bottomMargin = dp(3)
                                    }
                                )
                                addView(
                                    TextView(this@ExpenseHistoryActivity).apply {
                                        text = "→ $newVal"
                                        textSize = 10.5f
                                        typeface = Typeface.DEFAULT_BOLD
                                        setTextColor(amberText)
                                        setPadding(dp(7), dp(2), dp(7), dp(2))
                                        background = rounded(amberBg, 6, amberBorder)
                                    }
                                )
                            } else {
                                addView(
                                    label(oldVal, 10.5f, muted, false).apply {
                                        paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                                        maxLines = 1
                                        ellipsize = TextUtils.TruncateAt.END
                                    }
                                )
                                addView(label(" → ", 10.5f, muted, true))
                                addView(
                                    TextView(this@ExpenseHistoryActivity).apply {
                                        text = newVal
                                        textSize = 10.5f
                                        typeface = Typeface.DEFAULT_BOLD
                                        setTextColor(amberText)
                                        setPadding(dp(7), dp(2), dp(7), dp(2))
                                        background = rounded(amberBg, 6, amberBorder)
                                        maxLines = 1
                                        ellipsize = TextUtils.TruncateAt.END
                                    }
                                )
                            }
                        }
                        addView(valuesWrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    container.addView(rowBox, margins(top = topMargin))
                    return@forEachIndexed
                }
            }
            // Fallback for any legacy/unparseable entry
            container.addView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                    background = rounded(amberBg, 10, amberBorder)
                    addView(
                        label(rawLine, 10.5f, amberText, false).apply {
                            setLineSpacing(dp(2).toFloat(), 1f)
                        }
                    )
                },
                margins(top = topMargin)
            )
        }
    }

    private fun parseMemberAmountList(raw: String): Map<String, Double>? {
        if (raw.equals("None", ignoreCase = true) || raw.isBlank()) return emptyMap()
        val parts = raw.split(", ")
        val result = linkedMapOf<String, Double>()
        val pending = StringBuilder()
        for (part in parts) {
            if (pending.isNotEmpty()) pending.append(", ")
            pending.append(part)
            val candidate = pending.toString().trim()
            val match = MEMBER_AMOUNT_REGEX.matchEntire(candidate)
            if (match != null) {
                val name = match.groupValues[1].trim()
                val amount = match.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
                result[name] = (result[name] ?: 0.0) + amount
                pending.clear()
            }
        }
        return if (pending.isNotEmpty()) null else result
    }

    private fun populateCompactDiffGrid(
        container: LinearLayout,
        entries: List<DiffTileEntry>,
        rawNameToId: Map<String, String>
    ) {
        val group = currentGroup
        val isMultiFam = group?.isMultiFamily == true && families.isNotEmpty()
        val entryById = mutableMapOf<String, MutableList<DiffTileEntry>>()
        val unmatched = mutableListOf<DiffTileEntry>()
        entries.forEach { entry ->
            val id = rawNameToId[entry.rawKey]
            if (id != null) {
                entryById.getOrPut(id) { mutableListOf() }.add(entry)
            } else {
                unmatched.add(entry)
            }
        }

        if (isMultiFam && entryById.isNotEmpty()) {
            val buckets = ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(
                group,
                MultiFamilyHelper.buildFamilyBuckets(families, members, includeEmptyFamilies = false)
            )
            val coveredIds = mutableSetOf<String>()
            val visibleGroups = mutableListOf<Pair<String, List<DiffTileEntry>>>()
            buckets.forEach { bucket ->
                val groupEntries = mutableListOf<DiffTileEntry>()
                bucket.members.forEach { m ->
                    entryById[m.id]?.let {
                        coveredIds += m.id
                        groupEntries.addAll(it)
                    }
                }
                val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
                if (famTargetId != null) {
                    entryById[famTargetId]?.let {
                        coveredIds += famTargetId
                        groupEntries.addAll(it)
                    }
                }
                if (groupEntries.isNotEmpty()) {
                    visibleGroups += bucket.name to groupEntries
                }
            }
            val leftover = mutableListOf<DiffTileEntry>()
            entryById.forEach { (id, list) -> if (id !in coveredIds) leftover.addAll(list) }
            leftover.addAll(unmatched)
            if (leftover.isNotEmpty()) {
                visibleGroups += "Other" to leftover
            }
            visibleGroups.forEachIndexed { gIdx, (groupTitle, groupEntries) ->
                container.addView(
                    label(groupTitle.uppercase(Locale.getDefault()), 8.5f, muted, true).apply {
                        letterSpacing = 0.06f
                    },
                    margins(top = if (gIdx == 0) 0 else 7, bottom = 3)
                )
                renderCompactDiffTileGrid(container, groupEntries)
            }
        } else {
            val sortedMembers = ExpenseRowUi.sortMembersCurrentUserFirst(group, members)
            val ordered = mutableListOf<DiffTileEntry>()
            val seen = mutableSetOf<String>()
            sortedMembers.forEach { m ->
                entryById[m.id]?.let {
                    seen += m.id
                    ordered.addAll(it)
                }
            }
            entryById.forEach { (id, list) -> if (id !in seen) ordered.addAll(list) }
            ordered.addAll(unmatched)
            renderCompactDiffTileGrid(container, ordered)
        }
    }

    private fun renderCompactDiffTileGrid(
        container: LinearLayout,
        entries: List<DiffTileEntry>
    ) {
        val cols = 3
        val rows = entries.chunked(cols)
        rows.forEachIndexed { rowIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIdx in 0 until cols) {
                val item = rowItems.getOrNull(colIdx)
                val lp = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (colIdx > 0) marginStart = dp(2)
                    if (colIdx < cols - 1) marginEnd = dp(2)
                }
                if (item == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val oldAmt = item.oldAmount
                val newAmt = item.newAmount
                val tile = when {
                    oldAmt == null && newAmt != null -> buildCompactMemberTile(
                        name = item.name,
                        valueText = "+${formatCompactAmount(newAmt)}",
                        nameColor = accent,
                        bgColor = greenBg,
                        borderColor = themePalette.primaryBorder,
                        valueBgColor = themePalette.surface,
                        valueBorderColor = themePalette.primaryBorder,
                        valueColor = accent,
                        strikethrough = false
                    )
                    oldAmt != null && newAmt == null -> buildCompactMemberTile(
                        name = item.name,
                        valueText = "−${formatCompactAmount(oldAmt)}",
                        nameColor = dangerRed,
                        bgColor = dangerBg,
                        borderColor = dangerBorder,
                        valueBgColor = themePalette.surface,
                        valueBorderColor = dangerBorder,
                        valueColor = dangerRed,
                        strikethrough = true
                    )
                    oldAmt != null && newAmt != null && kotlin.math.abs(oldAmt - newAmt) > 0.009 -> buildCompactMemberTile(
                        name = item.name,
                        valueText = "${formatCompactAmount(oldAmt)}→${formatCompactAmount(newAmt)}",
                        nameColor = amberText,
                        bgColor = amberBg,
                        borderColor = amberBorder,
                        valueBgColor = themePalette.surface,
                        valueBorderColor = amberBorder,
                        valueColor = amberText,
                        strikethrough = false,
                        valueTextSize = 8.5f
                    )
                    else -> buildCompactMemberTile(
                        name = item.name,
                        valueText = formatCompactAmount(newAmt ?: oldAmt ?: 0.0),
                        nameColor = muted,
                        bgColor = themePalette.surface,
                        borderColor = line,
                        valueBgColor = canvas,
                        valueBorderColor = line,
                        valueColor = ink,
                        strikethrough = false
                    )
                }
                row.addView(tile, lp)
            }
            container.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 4 else 0))
        }
    }

    private fun buildCompactMemberTile(
        name: String,
        valueText: String,
        nameColor: Int,
        bgColor: Int,
        borderColor: Int,
        valueBgColor: Int,
        valueBorderColor: Int,
        valueColor: Int = ink,
        strikethrough: Boolean,
        valueTextSize: Float = 10f
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = rounded(bgColor, 10, borderColor)
        addView(
            label(name, 9.5f, nameColor, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(3) }
        )
        addView(
            TextView(this@ExpenseHistoryActivity).apply {
                text = valueText
                textSize = valueTextSize
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(valueColor)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (strikethrough) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setPadding(dp(2), 0, dp(2), 0)
                background = rounded(valueBgColor, 6, valueBorderColor)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(22)
            )
        )
    }

    private fun formatCompactAmount(amount: Double): String {
        val rounded = kotlin.math.round(amount * 100.0) / 100.0
        return if (kotlin.math.abs(rounded - rounded.toLong()) < 0.005) {
            String.format(Locale.getDefault(), "%,d", rounded.toLong())
        } else {
            String.format(Locale.getDefault(), "%,.2f", rounded)
        }
    }

    private fun openEditExpense(items: List<Expense>, isShared: Boolean) {
        val first = items.first()
        val intent = Intent(this, AddExpenseActivity::class.java)
            .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
            .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
        if (isShared && !first.splitId.isNullOrBlank()) {
            intent.putExtra(AddExpenseActivity.EXTRA_SPLIT_ID, first.splitId)
        } else {
            intent.putExtra(AddExpenseActivity.EXTRA_EXPENSE_ID, first.id)
        }
        startActivity(intent)
    }

    private fun confirmDeleteExpense(items: List<Expense>, isShared: Boolean, isSettlement: Boolean) {
        val msg = when {
            isSettlement -> "Delete this settlement? Balances will revert."
            isShared -> "Delete this entire shared expense (${items.size} contributions)?"
            else -> "Delete this expense?"
        }
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (isShared) {
                    repository.deleteSplitExpenses(groupId, items.map { it.id }) { result ->
                        if (isFinishing || isDestroyed) return@deleteSplitExpenses
                        result.onSuccess {
                            Toast.makeText(this, "Expense deleted", Toast.LENGTH_SHORT).show()
                            finish()
                        }.onFailure { error ->
                            Log.w("ExpenseHistory", "Delete shared expense failed", error)
                            Toast.makeText(this, "Couldn't delete expense.", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    repository.deleteExpense(groupId, items.first().id) { result ->
                        if (isFinishing || isDestroyed) return@deleteExpense
                        result.onSuccess {
                            Toast.makeText(
                                this,
                                if (isSettlement) "Settlement deleted" else "Expense deleted",
                                Toast.LENGTH_SHORT
                            ).show()
                            finish()
                        }.onFailure { error ->
                            Log.w("ExpenseHistory", "Delete expense failed", error)
                            Toast.makeText(this, "Couldn't delete expense.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun confirmDeleteSingleActivity(
        items: List<Expense>,
        allRevisions: List<EditHistoryEntry>,
        indexToRemove: Int,
        addedHidden: Boolean
    ) {
        AlertDialog.Builder(this)
            .setTitle("Delete activity?")
            .setMessage("This removes only this edit entry from history. The expense itself stays unchanged.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val remaining = allRevisions.filterIndexed { idx, _ -> idx != indexToRemove }
                val encoded = ExpenseRowUi.encodeEditHistoryEntries(remaining, hideAdded = addedHidden)
                repository.updateEditHistory(groupId, items.map { it.id }, encoded) { result ->
                    if (isFinishing || isDestroyed) return@updateEditHistory
                    result.onSuccess {
                        Toast.makeText(this, "Activity deleted", Toast.LENGTH_SHORT).show()
                        loadExpenseHistory()
                    }.onFailure { error ->
                        Log.w("ExpenseHistory", "Delete activity entry failed", error)
                        Toast.makeText(this, "Couldn't delete activity.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun confirmDeleteAddedActivity(
        items: List<Expense>,
        allRevisions: List<EditHistoryEntry>
    ) {
        AlertDialog.Builder(this)
            .setTitle("Delete activity?")
            .setMessage("This removes the added entry from activity history. The expense itself stays unchanged.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val encoded = ExpenseRowUi.encodeEditHistoryEntries(allRevisions, hideAdded = true)
                repository.updateEditHistory(groupId, items.map { it.id }, encoded) { result ->
                    if (isFinishing || isDestroyed) return@updateEditHistory
                    result.onSuccess {
                        Toast.makeText(this, "Activity deleted", Toast.LENGTH_SHORT).show()
                        loadExpenseHistory()
                    }.onFailure { error ->
                        Log.w("ExpenseHistory", "Delete added activity entry failed", error)
                        Toast.makeText(this, "Couldn't delete activity.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun confirmClearAllEditHistory(items: List<Expense>, addedHidden: Boolean) {
        AlertDialog.Builder(this)
            .setTitle("Clear edit history?")
            .setMessage("All edit history entries for this expense will be removed. The expense itself stays unchanged.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ ->
                val encoded = ExpenseRowUi.encodeEditHistoryEntries(emptyList(), hideAdded = addedHidden)
                repository.updateEditHistory(groupId, items.map { it.id }, encoded) { result ->
                    if (isFinishing || isDestroyed) return@updateEditHistory
                    result.onSuccess {
                        Toast.makeText(this, "Edit history cleared", Toast.LENGTH_SHORT).show()
                        loadExpenseHistory()
                    }.onFailure { error ->
                        Log.w("ExpenseHistory", "Clear edit history failed", error)
                        Toast.makeText(this, "Couldn't clear history.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun pill(textValue: String, textColor: Int, bgColor: Int, borderColor: Int? = null) =
        TextView(this).apply {
            text = textValue
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = rounded(bgColor, 7, borderColor)
            maxLines = 1
        }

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
    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
