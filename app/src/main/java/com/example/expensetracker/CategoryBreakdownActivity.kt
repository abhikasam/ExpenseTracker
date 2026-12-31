package com.example.expensetracker

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale

class CategoryBreakdownActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
        const val EXTRA_FILTER_MEMBER_ID = "expense_filter_member_id"
        const val EXTRA_FILTER_MEMBER_NAME = "expense_filter_member_name"
        const val EXTRA_FAMILY_KEY = "expense_family_key"
        const val EXTRA_FAMILY_NAME = "expense_family_name"
    }

    private data class PieSlice(
        val label: String,
        val value: Double,
        val color: Int
    )

    private var groupId: String = ""
    private var groupName: String = ""
    private var filterMemberId: String? = null
    private var filterMemberName: String? = null
    private var filterFamilyKey: String? = null
    private var filterFamilyName: String? = null
    private var currentGroup: ExpenseGroup? = null
    private var allMembers: List<GroupMember> = emptyList()
    private var allFamilies: List<GroupFamily> = emptyList()
    private var allExpenses: List<Expense> = emptyList()
    private var activeFilter: ExpenseDateFilter.Filter = ExpenseDateFilter.Filter()

    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var subtitleText: TextView
    private lateinit var filterBar: ExpenseDateFilter.FilterBarController
    private lateinit var chartsContainer: LinearLayout
    private var screenCreated = false

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val accent get() = themePalette.primaryText
    private val canvasColor get() = themePalette.canvas
    private val line get() = themePalette.line

    private val slicePalette get() = listOf(
        themePalette.primary,
        Color.rgb(73, 128, 164),
        Color.rgb(204, 126, 73),
        Color.rgb(144, 105, 164),
        Color.rgb(195, 155, 66),
        Color.rgb(186, 105, 119),
        Color.rgb(86, 134, 130)
    )

    private val memberPalette get() = listOf(
        themePalette.primary,
        Color.rgb(194, 120, 56),
        Color.rgb(55, 114, 156),
        Color.rgb(142, 92, 156),
        Color.rgb(176, 67, 79),
        Color.rgb(70, 140, 132)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        filterMemberId = intent.getStringExtra(EXTRA_FILTER_MEMBER_ID)?.takeIf { it.isNotBlank() }
        filterMemberName = intent.getStringExtra(EXTRA_FILTER_MEMBER_NAME)?.takeIf { it.isNotBlank() }
        filterFamilyKey = intent.getStringExtra(EXTRA_FAMILY_KEY)?.takeIf { it.isNotBlank() }
        filterFamilyName = intent.getStringExtra(EXTRA_FAMILY_NAME)?.takeIf { it.isNotBlank() }
        activeFilter = ExpenseDateFilter.fromIntent(intent)
        if (groupId.isBlank()) {
            finish()
            return
        }
        AppTheme.applySystemBars(this, themePalette)
        showLoadingScreen()
        loadDetails()
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (::themePalette.isInitialized && AppTheme.syncOrRecreate(this, themePalette.signature)) return
        if (screenCreated) loadDetails()
    }

    private fun requireVerifiedSession(): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.isEmailVerified == true) return true
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun showLoadingScreen() {
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(canvasColor)
            addView(label("Loading charts…", 15f, muted, false))
        }
        setContentView(loading)
    }

    private fun loadDetails() {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    Toast.makeText(this, "This group no longer exists.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                if (details.group.isPersonal && details.group.ownerUid != currentUser.uid) {
                    finish()
                    return@onSuccess
                }
                currentGroup = details.group
                groupName = details.group.name
                allMembers = details.members
                allFamilies = details.families
                allExpenses = details.expenses
                if (!screenCreated) {
                    createScreen()
                    screenCreated = true
                }
                updatePeriodTabs()
                renderCharts()
            }.onFailure { error ->
                Log.w("CategoryBreakdown", "Could not load group details", error)
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "Couldn't load spending charts.",
                    Toast.LENGTH_LONG
                ).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun createScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvasColor)
        }
        val pinnedHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvasColor)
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
        val titleStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val screenTitle = when {
            !filterFamilyName.isNullOrBlank() -> "${filterFamilyName} charts"
            filterMemberId == null -> "Spending charts"
            filterMemberName.equals("You", ignoreCase = true) -> "Your charts"
            !filterMemberName.isNullOrBlank() -> "${filterMemberName}'s charts"
            else -> "Member charts"
        }
        titleStack.addView(label(screenTitle, 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        subtitleText = label(groupName, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleStack.addView(subtitleText)
        topRow.addView(
            titleStack,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        )
        headerInner.addView(topRow)

        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            updatePeriodTabs()
            renderCharts()
        }
        filterBar.render(activeFilter)
        headerInner.addView(filterContainer, margins(top = 12))

        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        chartsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(chartsContainer)

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            val targetAlpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
            headerDivider.alpha = targetAlpha
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun scopedNonSettlementExpenses(): List<Expense> {
        val nonSettlement = allExpenses.filter { !it.isSettlement }
        if (!filterFamilyKey.isNullOrBlank()) {
            val buckets = MultiFamilyHelper.buildFamilyBuckets(allFamilies, allMembers, includeEmptyFamilies = true)
            val bucket = buckets.firstOrNull { it.key == filterFamilyKey }
            if (bucket != null) {
                val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
                val famMemberIds = bucket.members.map { it.id }.toSet()
                val famTargetIds = if (famTargetId != null) famMemberIds + famTargetId else famMemberIds
                return nonSettlement.filter { exp ->
                    exp.paidByMemberId in famTargetIds ||
                        exp.resolvedPayers.any { it.memberId in famTargetIds } ||
                        exp.splitShares.any { it.memberId in famTargetIds }
                }
            }
        }
        return filterMemberId?.let { id ->
            nonSettlement.filter { exp -> exp.resolvedPayers.any { it.memberId == id } }
        } ?: nonSettlement
    }

    private fun updatePeriodTabs() {
        val memberFiltered = scopedNonSettlementExpenses()
        filterBar.render(activeFilter, memberFiltered)
        subtitleText.text = listOfNotNull(groupName.ifBlank { null }, activeFilter.displayLabel())
            .joinToString(" · ")
    }

    private fun renderCharts() {
        chartsContainer.removeAllViews()
        val memberFiltered = scopedNonSettlementExpenses()
        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME &&
            activeFilter.mode != ExpenseDateFilter.Mode.THIS_MONTH &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(memberFiltered, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
            subtitleText.text = listOfNotNull(groupName.ifBlank { null }, activeFilter.displayLabel())
                .joinToString(" · ")
        }
        filterBar.render(activeFilter, memberFiltered)
        val scoped = ExpenseDateFilter.filterExpenses(memberFiltered, activeFilter)

        if (scoped.isEmpty()) {
            val who = when {
                !filterFamilyName.isNullOrBlank() -> "for $filterFamilyName "
                filterMemberName != null -> if (filterMemberName.equals("You", ignoreCase = true)) "for you " else "for $filterMemberName "
                else -> ""
            }
            val empty = card().apply {
                gravity = Gravity.CENTER
                addView(label("No spending yet", 16f, ink, true))
                addView(
                    label(
                        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME) {
                            "No expenses recorded ${who}for ${activeFilter.displayLabel()}."
                        } else {
                            "Add expenses ${who.trimEnd()} to see category pie charts."
                        },
                        13f,
                        muted,
                        false
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(5), 0, 0)
                    }
                )
            }
            chartsContainer.addView(empty)
            return
        }

        val totalSpend = if (filterMemberId != null) {
            scoped.sumOf { exp ->
                exp.resolvedPayers.filter { it.memberId == filterMemberId }.sumOf { it.amount }
            }
        } else {
            scoped.sumOf { it.amount }
        }
        val isSinglePersonView = filterMemberId != null
        val isPersonal = currentGroup?.isPersonal == true || isSinglePersonView
        val isLedgerGroup = !isPersonal && currentGroup?.isMultiFamily == true
        val memberNames = allMembers.associate { member ->
            member.id to ExpenseRowUi.displayMemberName(currentGroup, member)
        }
        val memberTotals = mutableMapOf<String, Double>()
        scoped.forEach { exp ->
            exp.resolvedPayers.forEach { payer ->
                memberTotals[payer.memberId] = (memberTotals[payer.memberId] ?: 0.0) + payer.amount
            }
        }
        val memberOrder = memberTotals.entries.sortedByDescending { it.value }
        val memberColors = memberOrder.mapIndexed { index, entry ->
            entry.key to memberPalette[index % memberPalette.size]
        }.toMap()

        // Sub-group / family aggregation for ledger groups
        val familyBuckets = if (isLedgerGroup) {
            MultiFamilyHelper.buildFamilyBuckets(allFamilies, allMembers, includeEmptyFamilies = true)
        } else {
            emptyList()
        }
        val targetIdToGroupKey = buildMap {
            familyBuckets.forEach { bucket ->
                bucket.family?.let { put(MultiFamilyHelper.familyTargetId(it.id), bucket.key) }
                bucket.members.forEach { m -> put(m.id, bucket.key) }
            }
        }
        val groupNameByKey = familyBuckets.associate { it.key to it.name }
        val groupTotals = mutableMapOf<String, Double>()
        if (isLedgerGroup) {
            scoped.forEach { exp ->
                exp.resolvedPayers.forEach { payer ->
                    val gKey = targetIdToGroupKey[payer.memberId] ?: "unassigned_${payer.memberId}"
                    groupTotals[gKey] = (groupTotals[gKey] ?: 0.0) + payer.amount
                }
            }
        }
        val groupOrder = groupTotals.entries.sortedByDescending { it.value }
        val groupColors = groupOrder.mapIndexed { index, entry ->
            entry.key to memberPalette[index % memberPalette.size]
        }.toMap()

        fun scopedAmount(exp: Expense): Double = if (filterMemberId != null) {
            exp.resolvedPayers.filter { it.memberId == filterMemberId }.sumOf { it.amount }
        } else {
            exp.amount
        }

        val byCategory = scoped.groupBy { it.category.ifBlank { "Other" } }
            .entries
            .sortedByDescending { entry -> entry.value.sumOf { scopedAmount(it) } }

        val overallSlices = byCategory.map { (category, items) ->
            PieSlice(
                label = category,
                value = items.sumOf { scopedAmount(it) },
                color = ExpenseRowUi.categoryColor(category)
            )
        }
        chartsContainer.addView(
            buildChartCard(
                title = "All categories",
                subtitle = "${byCategory.size} ${if (byCategory.size == 1) "category" else "categories"}",
                total = totalSpend,
                centerCaption = "Total",
                slices = overallSlices,
                categoryForIcons = null,
                trailingMeta = "100%"
            ),
            margins(bottom = 14)
        )

        if (isLedgerGroup && groupOrder.isNotEmpty()) {
            val groupSlices = groupOrder.map { (gKey, paidTotal) ->
                PieSlice(
                    label = groupNameByKey[gKey] ?: memberNames[gKey.removePrefix("unassigned_")] ?: "Other",
                    value = paidTotal,
                    color = groupColors[gKey] ?: accent
                )
            }
            chartsContainer.addView(
                buildChartCard(
                    title = "Contributions by group",
                    subtitle = "${groupOrder.size} ${if (groupOrder.size == 1) "sub-group" else "sub-groups"}",
                    total = totalSpend,
                    centerCaption = "Paid total",
                    slices = groupSlices,
                    categoryForIcons = null,
                    trailingMeta = "100%"
                ),
                margins(bottom = 14)
            )
        } else if (!isPersonal && allMembers.size > 1 && memberOrder.isNotEmpty()) {
            val personSlices = memberOrder.map { (memberId, paidTotal) ->
                PieSlice(
                    label = memberNames[memberId] ?: "Unknown",
                    value = paidTotal,
                    color = memberColors[memberId] ?: accent
                )
            }
            chartsContainer.addView(
                buildChartCard(
                    title = "Contributions by person",
                    subtitle = "${memberOrder.size} ${if (memberOrder.size == 1) "contributor" else "contributors"}",
                    total = totalSpend,
                    centerCaption = "Paid total",
                    slices = personSlices,
                    categoryForIcons = null,
                    trailingMeta = "100%"
                ),
                margins(bottom = 14)
            )
        }

        byCategory.forEach { (category, items) ->
            val categoryTotal = items.sumOf { scopedAmount(it) }
            val shareOfTotal = if (totalSpend > 0.0) (categoryTotal / totalSpend) * 100.0 else 0.0
            val subEntries = items
                .groupBy { it.subcategory?.takeIf { s -> s.isNotBlank() } ?: "Unspecified" }
                .entries
                .sortedByDescending { entry -> entry.value.sumOf { scopedAmount(it) } }

            val subSlices = subEntries.mapIndexed { index, (subName, subItems) ->
                val color = if (subName == "Unspecified") {
                    Color.rgb(180, 190, 185)
                } else {
                    slicePalette[index % slicePalette.size]
                }
                PieSlice(
                    label = subName,
                    value = subItems.sumOf { scopedAmount(it) },
                    color = color
                )
            }
            val contributionShares = when {
                isLedgerGroup -> {
                    val catGroups = mutableMapOf<String, Double>()
                    items.forEach { exp ->
                        exp.resolvedPayers.forEach { payer ->
                            val gKey = targetIdToGroupKey[payer.memberId] ?: "unassigned_${payer.memberId}"
                            catGroups[gKey] = (catGroups[gKey] ?: 0.0) + payer.amount
                        }
                    }
                    catGroups.entries
                        .sortedByDescending { it.value }
                        .map { (gKey, paid) ->
                            PieSlice(
                                label = groupNameByKey[gKey] ?: memberNames[gKey.removePrefix("unassigned_")] ?: "Other",
                                value = paid,
                                color = groupColors[gKey] ?: accent
                            )
                        }
                }
                !isPersonal && allMembers.size > 1 -> {
                    val catPayers = mutableMapOf<String, Double>()
                    items.forEach { exp ->
                        exp.resolvedPayers.forEach { payer ->
                            catPayers[payer.memberId] = (catPayers[payer.memberId] ?: 0.0) + payer.amount
                        }
                    }
                    catPayers.entries
                        .sortedByDescending { it.value }
                        .map { (memberId, paid) ->
                            PieSlice(
                                label = memberNames[memberId] ?: "Unknown",
                                value = paid,
                                color = memberColors[memberId] ?: accent
                            )
                        }
                }
                else -> emptyList()
            }
            chartsContainer.addView(
                buildChartCard(
                    title = category,
                    subtitle = "${subEntries.size} ${if (subEntries.size == 1) "sub-category" else "sub-categories"}",
                    total = categoryTotal,
                    centerCaption = "${formatPercent(shareOfTotal)}% of total",
                    slices = subSlices,
                    categoryForIcons = category,
                    trailingMeta = "${formatPercent(shareOfTotal)}% of total",
                    headerDotColor = ExpenseRowUi.categoryColor(category),
                    personContributions = contributionShares,
                    contributionsLabel = if (isLedgerGroup) "Paid by group" else "Paid by"
                ),
                margins(bottom = 14)
            )
        }
    }

    private fun buildChartCard(
        title: String,
        subtitle: String,
        total: Double,
        centerCaption: String,
        slices: List<PieSlice>,
        categoryForIcons: String?,
        trailingMeta: String,
        headerDotColor: Int? = null,
        personContributions: List<PieSlice> = emptyList(),
        contributionsLabel: String = "Paid by"
    ): LinearLayout {
        val cardView = card()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (headerDotColor != null) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(headerDotColor)
                }
            }
            header.addView(
                dot,
                LinearLayout.LayoutParams(dp(11), dp(11)).apply { marginEnd = dp(8) }
            )
        }
        val titleColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleColumn.addView(label(title, 17f, ink, true))
        titleColumn.addView(label(subtitle, 12f, muted, false))
        header.addView(titleColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val rightMeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        rightMeta.addView(label("₹${formatAmount(total)}", 15f, ink, true))
        rightMeta.addView(label(trailingMeta, 11f, muted, false))
        header.addView(rightMeta)
        cardView.addView(header, margins(bottom = 14))

        val chartView = DonutPieChartView(
            context = this,
            slices = slices,
            centerTop = "₹${formatCompactAmount(total)}",
            centerBottom = centerCaption
        )
        cardView.addView(
            chartView,
            LinearLayout.LayoutParams(dp(178), dp(178)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        )

        slices.forEachIndexed { index, slice ->
            val pct = if (total > 0.0) (slice.value / total) * 100.0 else 0.0
            val legendRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val subIconItem = categoryForIcons?.let { ExpenseSubcategories.findItem(it, slice.label) }
            if (subIconItem != null) {
                legendRow.addView(
                    ImageView(this).apply {
                        val iconFg = if (themePalette.isDark) brightenForDark(slice.color) else slice.color
                        setImageDrawable(ExpenseSubcategories.iconDrawable(subIconItem.pathData, iconFg))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(4), dp(4), dp(4), dp(4))
                        background = rounded(tintColor(slice.color), 7)
                    },
                    LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(9) }
                )
            } else {
                val dot = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(slice.color)
                    }
                }
                legendRow.addView(
                    dot,
                    LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                        marginStart = dp(4)
                        marginEnd = dp(11)
                    }
                )
            }
            legendRow.addView(
                label(slice.label, 14f, ink, false).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            legendRow.addView(
                label("${formatPercent(pct)}%", 12f, muted, true).apply {
                    setPadding(dp(6), 0, dp(10), 0)
                }
            )
            legendRow.addView(label("₹${formatAmount(slice.value)}", 13f, ink, true))
            cardView.addView(
                legendRow,
                margins(bottom = if (index == slices.lastIndex && personContributions.isEmpty()) 0 else 9)
            )
        }

        if (personContributions.isNotEmpty() && total > 0.0) {
            cardView.addView(
                View(this).apply { setBackgroundColor(line) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    topMargin = dp(4)
                    bottomMargin = dp(10)
                }
            )
            cardView.addView(
                label(contributionsLabel, 11f, muted, true),
                margins(bottom = 7)
            )
            val stackedBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipToOutline = true
                background = rounded(themePalette.surfaceMuted, 6)
            }
            personContributions.forEachIndexed { index, person ->
                val weight = (person.value / total).toFloat().coerceAtLeast(0.01f)
                stackedBar.addView(
                    View(this).apply { setBackgroundColor(person.color) },
                    LinearLayout.LayoutParams(0, dp(8), weight).apply {
                        if (index > 0) marginStart = dp(2)
                    }
                )
            }
            cardView.addView(stackedBar, margins(bottom = 9))

            personContributions.forEachIndexed { index, person ->
                val pct = (person.value / total) * 100.0
                val pRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                pRow.addView(
                    View(this).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(person.color)
                        }
                    },
                    LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) }
                )
                pRow.addView(
                    label(person.label, 12f, ink, false).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                pRow.addView(
                    label("${formatPercent(pct)}%", 11f, muted, true).apply {
                        setPadding(dp(6), 0, dp(8), 0)
                    }
                )
                pRow.addView(label("₹${formatAmount(person.value)}", 12f, ink, true))
                cardView.addView(
                    pRow,
                    margins(bottom = if (index == personContributions.lastIndex) 0 else 5)
                )
            }
        }
        return cardView
    }

    private inner class DonutPieChartView(
        context: android.content.Context,
        private val slices: List<PieSlice>,
        private val centerTop: String,
        private val centerBottom: String
    ) : View(context) {
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        private val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = themePalette.surface
        }
        private val topTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
        }
        private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted
            textAlign = Paint.Align.CENTER
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
        }
        private val oval = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val total = slices.sumOf { it.value }
            if (total <= 0.0) return

            val strokeWidth = dp(24).toFloat()
            val inset = strokeWidth / 2f + dp(4).toFloat()
            oval.set(inset, inset, width - inset, height - inset)
            arcPaint.strokeWidth = strokeWidth
            gapPaint.strokeWidth = strokeWidth + 2f

            val gapDegrees = if (slices.size > 1) 2.2f else 0f
            var startAngle = -90f
            slices.forEach { slice ->
                val rawSweep = ((slice.value / total) * 360.0).toFloat()
                if (rawSweep <= 0f) return@forEach
                arcPaint.color = slice.color
                val drawSweep = (rawSweep - gapDegrees).coerceAtLeast(0.8f)
                canvas.drawArc(oval, startAngle + gapDegrees / 2f, drawSweep, false, arcPaint)
                startAngle += rawSweep
            }

            val cx = width / 2f
            val cy = height / 2f
            canvas.drawText(centerTop, cx, cy + dp(2), topTextPaint)
            canvas.drawText(centerBottom, cx, cy + dp(18), subTextPaint)
        }
    }

    private fun tintColor(color: Int): Int = if (themePalette.isDark) {
        val base = themePalette.surface
        Color.rgb(
            (Color.red(color) * 0.24 + Color.red(base) * 0.76).toInt(),
            (Color.green(color) * 0.24 + Color.green(base) * 0.76).toInt(),
            (Color.blue(color) * 0.24 + Color.blue(base) * 0.76).toInt()
        )
    } else {
        Color.rgb(
            (Color.red(color) * 0.13 + 255 * 0.87).toInt(),
            (Color.green(color) * 0.13 + 255 * 0.87).toInt(),
            (Color.blue(color) * 0.13 + 255 * 0.87).toInt()
        )
    }

    private fun brightenForDark(color: Int): Int = Color.rgb(
        (Color.red(color) * 0.68 + 255 * 0.32).toInt(),
        (Color.green(color) * 0.68 + 255 * 0.32).toInt(),
        (Color.blue(color) * 0.68 + 255 * 0.32).toInt()
    )

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(themePalette.surface, 20, line)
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

    private fun formatAmount(amount: Double): String =
        String.format(Locale.getDefault(), "%,.2f", amount)

    private fun formatCompactAmount(amount: Double): String = when {
        amount >= 100000.0 -> String.format(Locale.getDefault(), "%.1fL", amount / 100000.0)
        amount >= 10000.0 -> String.format(Locale.getDefault(), "%.1fk", amount / 1000.0)
        amount % 1.0 == 0.0 -> String.format(Locale.getDefault(), "%,.0f", amount)
        else -> String.format(Locale.getDefault(), "%,.2f", amount)
    }

    private fun formatPercent(value: Double): String =
        if (value >= 10.0 || value % 1.0 < 0.05) String.format(Locale.US, "%.0f", value)
        else String.format(Locale.US, "%.1f", value)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
