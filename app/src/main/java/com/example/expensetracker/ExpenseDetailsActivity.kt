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

class ExpenseDetailsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_GROUP_NAME = "group_name"
        const val EXTRA_EXPENSE_ID = "expense_id"
        const val EXTRA_SPLIT_ID = "split_id"

        private const val ICON_BACK = "M15,6L9,12L15,18"
        private const val ICON_HISTORY = "M12,8V12L15,14M3,12A9,9 0 1,0 5.64,5.64L3,8M3,3V8H8"
        private const val ICON_EDIT = "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"
        private const val ICON_TRASH = "M4,7H20M9,7V4H15V7M6,7L7,20H17L18,7M10,11V17M14,11V17"
    }

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId: String = ""
    private var groupName: String = ""
    private var expenseId: String? = null
    private var splitId: String? = null

    private var currentGroup: ExpenseGroup? = null
    private var members: List<GroupMember> = emptyList()
    private var families: List<GroupFamily> = emptyList()

    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var bodyContainer: LinearLayout

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val greenBg get() = themePalette.primaryLight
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
        loadExpense()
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
        titleText = label("Expense details", 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleText = label(groupName.ifBlank { "Group" }, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleStack.addView(titleText)
        titleStack.addView(subtitleText)
        topRow.addView(titleStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        renderLoadingSkeleton()
        content.addView(bodyContainer, matchWrap())

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun renderLoadingSkeleton() {
        bodyContainer.removeAllViews()
        val block = themePalette.surfaceMuted
        bodyContainer.addView(
            card().apply {
                addView(
                    View(this@ExpenseDetailsActivity).apply { background = rounded(block, 8) },
                    LinearLayout.LayoutParams(dp(96), dp(22)).apply { bottomMargin = dp(16) }
                )
                addView(
                    View(this@ExpenseDetailsActivity).apply { background = rounded(block, 10) },
                    LinearLayout.LayoutParams(dp(150), dp(34)).apply { bottomMargin = dp(10) }
                )
                addView(
                    View(this@ExpenseDetailsActivity).apply { background = rounded(block, 6) },
                    LinearLayout.LayoutParams(dp(190), dp(14))
                )
            },
            margins(bottom = 12)
        )
        bodyContainer.addView(
            card().apply {
                repeat(2) { idx ->
                    addView(
                        View(this@ExpenseDetailsActivity).apply { background = rounded(block, 10) },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply {
                            if (idx == 0) bottomMargin = dp(10)
                        }
                    )
                }
            },
            margins(bottom = 12)
        )
    }

    private fun loadExpense() {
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
                renderDetails(matched)
            }.onFailure { error ->
                Log.w("ExpenseDetails", "Failed to load expense details", error)
                bodyContainer.removeAllViews()
                bodyContainer.addView(
                    card().apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(20), dp(26), dp(20), dp(26))
                        addView(label("Couldn't load expense details.", 14f, dangerRed, true))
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
                    TextView(this@ExpenseDetailsActivity).apply {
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

    private fun renderDetails(items: List<Expense>) {
        bodyContainer.removeAllViews()
        val first = items.first()
        val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
        val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
        val isSettlement = first.isSettlement
        titleText.text = if (isSettlement) "Settlement details" else "Expense details"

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
        topBadges.addView(pill(typeLabel, accent, greenBg, themePalette.primaryBorder))
        if (!paymentMethod.isNullOrBlank()) {
            val pmBadge = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(7), dp(3), dp(9), dp(3))
                background = rounded(canvas, 10, line)
                addView(
                    ImageView(this@ExpenseDetailsActivity).apply {
                        setImageDrawable(SettleUpActivity.paymentBadgeDrawable(paymentMethod))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(5) }
                )
                addView(label(paymentMethod, 11f, ink, true))
            }
            topBadges.addView(
                pmBadge,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(8) }
            )
        }
        topBadges.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        topBadges.addView(label(ExpenseDateTime.formatForRow(first.date), 12f, muted, false))
        summaryCard.addView(topBadges, margins(bottom = 14))

        val headingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val matchedSub = if (!isSettlement) ExpenseSubcategories.findItem(first.category, subcategory) else null
        if (matchedSub != null) {
            headingRow.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(matchedSub.pathData, accent))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    background = rounded(greenBg, 11)
                },
                LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(11) }
            )
        }
        val headingStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headingStack.addView(label(if (isSettlement) "Settlement" else first.category, 18.5f, ink, true))
        if (!subcategory.isNullOrBlank()) {
            headingStack.addView(
                label(subcategory, 13.5f, muted, false).apply {
                    setPadding(0, dp(1), 0, 0)
                }
            )
        }
        headingRow.addView(headingStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headingRow.addView(
            label("₹${formatAmount(totalAmount)}", 23f, ink, true).apply {
                letterSpacing = -0.02f
                setPadding(dp(12), 0, 0, 0)
            }
        )
        summaryCard.addView(headingRow)

        if (note.isNotBlank()) {
            val noteBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(canvas, 12, line)
                addView(label("NOTE", 9.5f, muted, true).apply { letterSpacing = 0.08f })
                addView(
                    label(note, 13.5f, ink, false).apply {
                        setPadding(0, dp(3), 0, 0)
                        setLineSpacing(dp(2).toFloat(), 1f)
                    }
                )
            }
            summaryCard.addView(noteBox, margins(top = 14))
        }

        if (ExpenseRowUi.canViewActivity(currentGroup) && !ExpenseRowUi.isAddedActivityHidden(items)) {
            val creator = items
                .filter { !it.createdByUid.isNullOrBlank() || !it.createdByName.isNullOrBlank() }
                .minByOrNull { if (it.createdAtMillis > 0L) it.createdAtMillis else Long.MAX_VALUE }
            val addedBy = creator?.let {
                ExpenseRowUi.resolveAuditActorName(members, it.createdByUid, it.createdByName)
            }
            if (!addedBy.isNullOrBlank()) {
                val addedWhen = if (creator.createdAtMillis > 0L) {
                    val fmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
                    " (on ${fmt.format(Date(creator.createdAtMillis))})"
                } else {
                    ""
                }
                summaryCard.addView(
                    label("Added by $addedBy$addedWhen", 11.5f, muted, false).apply {
                        setPadding(0, dp(12), 0, 0)
                    }
                )
            }
        }
        bodyContainer.addView(summaryCard, margins(bottom = 12))

        // Paid by / Settlement transfer Card
        if (isSettlement) {
            val fromName = memberNamesMap[first.resolvedPayers.firstOrNull()?.memberId] ?: "Unknown"
            val toName = memberNamesMap[first.splitShares.firstOrNull()?.memberId] ?: "Unknown"
            val transferCard = card()
            transferCard.addView(
                label("TRANSFER", 10.5f, muted, true).apply { letterSpacing = 0.08f },
                margins(bottom = 10)
            )
            transferCard.addView(buildMemberAmountRow(fromName, "Paid", totalAmount), margins(bottom = 8))
            transferCard.addView(buildMemberAmountRow(toName, "Received", totalAmount))
            bodyContainer.addView(transferCard, margins(bottom = 12))
        } else {
            val payersMap = if (isShared) {
                items.groupBy { it.paidByMemberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
            } else {
                first.resolvedPayers.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.amount } }
            }.filterValues { it > 0.009 }
            if (payersMap.isNotEmpty()) {
                val paidCard = card()
                paidCard.addView(
                    buildSectionHeader("PAID BY", "₹${formatAmount(payersMap.values.sum())}"),
                    margins(bottom = 12)
                )
                populateGroupedAmountGrid(paidCard, payersMap, memberNamesMap)
                bodyContainer.addView(paidCard, margins(bottom = 12))
            }

            if (isSplit && first.splitShares.isNotEmpty()) {
                val sharesMap = first.splitShares
                    .groupBy { it.memberId }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
                    .filterValues { it > 0.009 }
                if (sharesMap.isNotEmpty()) {
                    val splitCard = card()
                    splitCard.addView(
                        buildSectionHeader("SPLIT AMONG", "₹${formatAmount(sharesMap.values.sum())}"),
                        margins(bottom = 12)
                    )
                    populateGroupedAmountGrid(splitCard, sharesMap, memberNamesMap)
                    bodyContainer.addView(splitCard, margins(bottom = 12))
                }
            }
        }

        // Actions section: View History, Edit Expense, Delete Expense
        val canViewHistory = ExpenseRowUi.canViewActivity(currentGroup)
        val canDelete = ExpenseRowUi.canDeleteExpense(currentGroup)

        val actionsCard = card().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        actionsCard.addView(
            label("ACTIONS", 10.5f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 10)
        )
        var actionAdded = false
        if (canViewHistory) {
            actionsCard.addView(
                actionButton(
                    text = "View history",
                    iconPath = ICON_HISTORY,
                    textColor = accent,
                    bgColor = greenBg,
                    borderColor = themePalette.primaryBorder
                ) { openHistory(items, isShared) }
            )
            actionAdded = true
        }
        if (!isSettlement) {
            actionsCard.addView(
                actionButton(
                    text = "Edit expense",
                    iconPath = ICON_EDIT,
                    textColor = Color.WHITE,
                    bgColor = green,
                    borderColor = null
                ) { openEdit(items, isShared) },
                margins(top = if (actionAdded) 8 else 0)
            )
            actionAdded = true
        }
        if (canDelete) {
            actionsCard.addView(
                actionButton(
                    text = if (isSettlement) "Delete settlement" else "Delete expense",
                    iconPath = ICON_TRASH,
                    textColor = dangerRed,
                    bgColor = dangerBg,
                    borderColor = dangerBorder
                ) { confirmDelete(items, isShared, isSettlement) },
                margins(top = if (actionAdded) 8 else 0)
            )
            actionAdded = true
        }
        if (actionAdded) {
            bodyContainer.addView(actionsCard)
        }
    }

    private fun buildSectionHeader(title: String, rightText: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                label(title, 10.5f, muted, true).apply { letterSpacing = 0.08f },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(label(rightText, 12f, accent, true))
        }

    private fun populateGroupedAmountGrid(
        cardView: LinearLayout,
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
                val headerRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        label(groupTitle.uppercase(Locale.getDefault()), 10.5f, muted, true).apply {
                            letterSpacing = 0.06f
                        },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    addView(label("₹${formatCompactAmount(groupSum)}", 11.5f, accent, true))
                }
                cardView.addView(
                    headerRow,
                    margins(top = if (gIdx == 0) 0 else 10, bottom = 6)
                )
                renderAmountTileGrid(cardView, entries)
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
            renderAmountTileGrid(cardView, ordered)
        }
    }

    private fun renderAmountTileGrid(
        cardView: LinearLayout,
        entries: List<Pair<String, Double>>
    ) {
        val cols = 3
        val rows = entries.chunked(cols)
        val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        rows.forEachIndexed { rowIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIdx in 0 until cols) {
                val item = rowItems.getOrNull(colIdx)
                val lp = LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                    if (colIdx > 0) marginStart = dp(3)
                    if (colIdx < cols - 1) marginEnd = dp(3)
                }
                if (item == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val (name, amt) = item
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    background = GradientDrawable().apply {
                        setColor(greenBg)
                        cornerRadius = dp(12).toFloat()
                        setStroke(strokePx, if (themePalette.isDark) themePalette.primaryBorder else green)
                    }
                    addView(
                        label(name, 11.5f, accent, true).apply {
                            gravity = Gravity.CENTER
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(4) }
                    )
                    addView(
                        TextView(this@ExpenseDetailsActivity).apply {
                            text = formatCompactAmount(amt)
                            textSize = 12f
                            typeface = Typeface.DEFAULT_BOLD
                            setTextColor(ink)
                            gravity = Gravity.CENTER
                            maxLines = 1
                            background = rounded(themePalette.surface, 8, themePalette.primaryBorder)
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(30)
                        )
                    )
                }
                row.addView(tile, lp)
            }
            cardView.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 6 else 0))
        }
    }

    private fun formatCompactAmount(amount: Double): String {
        val rounded = kotlin.math.round(amount * 100.0) / 100.0
        return if (kotlin.math.abs(rounded - rounded.toLong()) < 0.005) {
            String.format(Locale.getDefault(), "%,d", rounded.toLong())
        } else {
            String.format(Locale.getDefault(), "%,.2f", rounded)
        }
    }

    private fun buildMemberAmountRow(name: String, subtitle: String?, amount: Double): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(12), dp(8))
            background = rounded(canvas, 12, line)
            addView(
                TextView(this@ExpenseDetailsActivity).apply {
                    text = name.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(accent)
                    background = rounded(greenBg, 16)
                },
                LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) }
            )
            val nameCol = LinearLayout(this@ExpenseDetailsActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            nameCol.addView(
                label(name, 14f, ink, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
            if (!subtitle.isNullOrBlank()) {
                nameCol.addView(label(subtitle, 11.5f, muted, false))
            }
            addView(nameCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(label("₹${formatAmount(amount)}", 14.5f, ink, true))
        }

    private fun actionButton(
        text: String,
        iconPath: String,
        textColor: Int,
        bgColor: Int,
        borderColor: Int?,
        onClick: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = rounded(bgColor, 14, borderColor)
        isClickable = true
        isFocusable = true
        addView(
            ImageView(this@ExpenseDetailsActivity).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(iconPath, textColor))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(8) }
        )
        addView(label(text, 14f, textColor, true))
        setOnClickListener { onClick() }
    }

    private fun openHistory(items: List<Expense>, isShared: Boolean) {
        val first = items.first()
        val intent = Intent(this, ExpenseHistoryActivity::class.java)
            .putExtra(ExpenseHistoryActivity.EXTRA_GROUP_ID, groupId)
            .putExtra(ExpenseHistoryActivity.EXTRA_GROUP_NAME, groupName)
        if (isShared && !first.splitId.isNullOrBlank()) {
            intent.putExtra(ExpenseHistoryActivity.EXTRA_SPLIT_ID, first.splitId)
        } else {
            intent.putExtra(ExpenseHistoryActivity.EXTRA_EXPENSE_ID, first.id)
        }
        startActivity(intent)
    }

    private fun openEdit(items: List<Expense>, isShared: Boolean) {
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

    private fun confirmDelete(items: List<Expense>, isShared: Boolean, isSettlement: Boolean) {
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
                            Log.w("ExpenseDetails", "Delete shared expense failed", error)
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
                            Log.w("ExpenseDetails", "Delete expense failed", error)
                            Toast.makeText(this, "Couldn't delete expense.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun pill(textValue: String, textColor: Int, bgColor: Int, borderColor: Int? = null) =
        TextView(this).apply {
            text = textValue
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            setPadding(dp(9), dp(3), dp(9), dp(3))
            background = rounded(bgColor, 8, borderColor)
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
