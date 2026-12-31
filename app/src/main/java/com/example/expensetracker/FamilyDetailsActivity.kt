package com.example.expensetracker

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale
import kotlin.math.abs

class FamilyDetailsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
        const val EXTRA_FAMILY_KEY = "family_key"
        const val EXTRA_FAMILY_NAME = "family_name"
    }

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId: String = ""
    private var groupName: String = ""
    private var familyKey: String = ""
    private var familyName: String = ""
    private var currentGroup: ExpenseGroup? = null
    private var allMembers: List<GroupMember> = emptyList()
    private var allFamilies: List<GroupFamily> = emptyList()
    private var allExpenses: List<Expense> = emptyList()
    private var activeFilter: ExpenseDateFilter.Filter = ExpenseDateFilter.Filter()
    private lateinit var filterBar: ExpenseDateFilter.FilterBarController

    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var heroPeriodText: TextView
    private lateinit var heroPaidText: TextView
    private lateinit var heroShareText: TextView
    private lateinit var heroNetText: TextView
    private lateinit var membersCard: LinearLayout
    private lateinit var membersContainer: LinearLayout
    private lateinit var balancesCard: LinearLayout
    private lateinit var balancesContainer: LinearLayout
    private lateinit var txHeadingText: TextView
    private lateinit var txContainer: LinearLayout
    private var screenCreated = false

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val oweRed = Color.rgb(176, 49, 57)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)
    private val pencilPath = "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"
    private val canEditMembers: Boolean
        get() = currentGroup?.let {
            !it.isPersonal && it.ownerUid == FirebaseAuth.getInstance().currentUser?.uid
        } == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        familyKey = intent.getStringExtra(EXTRA_FAMILY_KEY).orEmpty()
        familyName = intent.getStringExtra(EXTRA_FAMILY_NAME).orEmpty()
        if (groupId.isBlank() || familyKey.isBlank()) {
            finish()
            return
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        showLoadingScreen()
        loadDetails()
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (screenCreated) {
            loadDetails()
        }
    }

    private fun requireVerifiedSession(): Boolean {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || !user.isEmailVerified) {
            startActivity(
                Intent(this, AuthActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
            return false
        }
        return true
    }

    private fun showLoadingScreen() {
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(canvas)
            addView(label("Loading family details…", 15f, muted, false))
        }
        setContentView(loading)
    }

    private fun createScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(36), dp(22), dp(48))
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                dp(22) + insets.left,
                dp(18) + insets.top,
                dp(22) + insets.right,
                dp(30) + insets.bottom
            )
            windowInsets
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = "‹"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(green)
            background = rounded(Color.rgb(231, 240, 234), 22)
            contentDescription = "Back"
            isClickable = true
            isFocusable = true
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        titleText = label(familyName.ifBlank { "Family" }, 22f, ink, true)
        subtitleText = label(groupName, 12f, muted, false)
        titleCol.addView(titleText)
        titleCol.addView(subtitleText)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(topRow, margins(bottom = 18))

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            background = rounded(green, 24)
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(
            label("TOTAL PAID BY FAMILY", 11.5f, Color.rgb(200, 220, 207), true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        heroPeriodText = label("All time", 12.5f, Color.rgb(223, 236, 226), false)
        heroTop.addView(heroPeriodText)
        hero.addView(heroTop)
        heroPaidText = label("₹0.00", 32f, Color.WHITE, true).apply {
            setPadding(0, dp(8), 0, dp(8))
        }
        hero.addView(heroPaidText)
        val heroMetaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroShareText = label("Family share: ₹0.00", 13f, Color.rgb(210, 228, 215), false)
        heroMetaRow.addView(heroShareText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroNetText = label("Settled", 13f, Color.WHITE, true)
        heroMetaRow.addView(heroNetText)
        hero.addView(heroMetaRow)
        content.addView(hero, margins(bottom = 12))

        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            renderDetails()
        }
        filterBar.render(activeFilter)
        content.addView(filterContainer, margins(bottom = 14))

        membersCard = card()
        membersCard.addView(label("Members (1:1 equal inside family)", 16.5f, ink, true), margins(bottom = 4))
        membersCard.addView(
            label("Paid out of pocket vs equal share of what the family owes.", 12f, muted, false),
            margins(bottom = 12)
        )
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        membersCard.addView(membersContainer)
        content.addView(membersCard, margins(bottom = 14))

        balancesCard = card()
        balancesCard.addView(label("Within-family equalization", 16.5f, ink, true), margins(bottom = 4))
        balancesCard.addView(
            label("How members inside this family can settle up equally (1:1:1…).", 12f, muted, false),
            margins(bottom = 10)
        )
        balancesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        balancesCard.addView(balancesContainer)
        content.addView(balancesCard, margins(bottom = 22))

        txHeadingText = label("Family transactions", 18f, ink, true)
        content.addView(txHeadingText, margins(bottom = 12))
        txContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(txContainer)

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun loadDetails() {
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    Toast.makeText(this, "This group no longer exists.", Toast.LENGTH_SHORT).show()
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
                renderDetails()
            }.onFailure { error ->
                Log.w("FamilyDetails", "Could not load family details", error)
                Toast.makeText(this, "Couldn't load family details.", Toast.LENGTH_LONG).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun renderDetails() {
        val buckets = MultiFamilyHelper.buildFamilyBuckets(allFamilies, allMembers, includeEmptyFamilies = true)
        val bucket = buckets.firstOrNull { it.key == familyKey }
            ?: buckets.firstOrNull { it.name.equals(familyName, ignoreCase = true) }
        if (bucket == null) {
            Toast.makeText(this, "This family no longer exists.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        familyKey = bucket.key
        familyName = bucket.name

        val ratioText = if (bucket.isCustomRatio) {
            "Ratio ${MultiFamilyHelper.formatRatioShort(bucket.effectiveRatio)} (custom)"
        } else {
            "Ratio ${MultiFamilyHelper.formatRatioShort(bucket.effectiveRatio)} (auto)"
        }
        val includedMembers = bucket.members.filter { it.includeInFamilySplit }
        val countText = if (includedMembers.size < bucket.members.size) {
            "${bucket.members.size} members (${includedMembers.size} included)"
        } else {
            "${bucket.members.size} ${if (bucket.members.size == 1) "member" else "members"}"
        }
        titleText.text = bucket.name
        subtitleText.text = listOfNotNull(groupName.ifBlank { null }, countText, ratioText).joinToString(" · ")

        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(allExpenses, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
        }
        filterBar.render(activeFilter, allExpenses)
        val filteredExpenses = ExpenseDateFilter.filterExpenses(allExpenses, activeFilter)
        heroPeriodText.text = activeFilter.displayLabel()

        val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
        val famMemberIds = bucket.members.map { it.id }.toSet()
        val famTargetIds = if (famTargetId != null) famMemberIds + famTargetId else famMemberIds

        val directPaidByMember = mutableMapOf<String, Double>()
        val directShareByMember = mutableMapOf<String, Double>()
        val directSettledPaidByMember = mutableMapOf<String, Double>()
        val directSettledReceivedByMember = mutableMapOf<String, Double>()
        var famLevelPaid = 0.0
        var famLevelShare = 0.0
        var famLevelSettledPaid = 0.0
        var famLevelSettledReceived = 0.0

        filteredExpenses.forEach { exp ->
            if (exp.resolvedType != EXPENSE_TYPE_SPLIT || exp.splitShares.isEmpty()) return@forEach
            if (exp.isSettlement) {
                exp.resolvedPayers.forEach { payer ->
                    when {
                        payer.memberId in famMemberIds ->
                            directSettledPaidByMember[payer.memberId] = (directSettledPaidByMember[payer.memberId] ?: 0.0) + payer.amount
                        famTargetId != null && payer.memberId == famTargetId ->
                            famLevelSettledPaid += payer.amount
                    }
                }
                exp.splitShares.forEach { share ->
                    when {
                        share.memberId in famMemberIds ->
                            directSettledReceivedByMember[share.memberId] = (directSettledReceivedByMember[share.memberId] ?: 0.0) + share.amount
                        famTargetId != null && share.memberId == famTargetId ->
                            famLevelSettledReceived += share.amount
                    }
                }
                return@forEach
            }
            exp.resolvedPayers.forEach { payer ->
                when {
                    payer.memberId in famMemberIds ->
                        directPaidByMember[payer.memberId] = (directPaidByMember[payer.memberId] ?: 0.0) + payer.amount
                    famTargetId != null && payer.memberId == famTargetId ->
                        famLevelPaid += payer.amount
                }
            }
            exp.splitShares.forEach { share ->
                when {
                    share.memberId in famMemberIds ->
                        directShareByMember[share.memberId] = (directShareByMember[share.memberId] ?: 0.0) + share.amount
                    famTargetId != null && share.memberId == famTargetId ->
                        famLevelShare += share.amount
                }
            }
        }

        val totalFamilyPaid = directPaidByMember.values.sum() + famLevelPaid
        val totalFamilyShare = directShareByMember.values.sum() + famLevelShare
        val totalSettledPaid = directSettledPaidByMember.values.sum() + famLevelSettledPaid
        val totalSettledReceived = directSettledReceivedByMember.values.sum() + famLevelSettledReceived
        val familyNet = (totalFamilyPaid - totalFamilyShare) + totalSettledPaid - totalSettledReceived

        heroPaidText.text = "₹${formatAmount(totalFamilyPaid)}"
        heroShareText.text = "Family share: ₹${formatAmount(totalFamilyShare)}"
        heroNetText.text = when {
            familyNet > 0.009 -> "Gets back ₹${formatAmount(familyNet)}"
            familyNet < -0.009 -> "Owes ₹${formatAmount(-familyNet)}"
            else -> "Settled"
        }

        val memberNamesMap = buildMap {
            allMembers.forEach { m -> put(m.id, ExpenseRowUi.displayMemberName(currentGroup, m)) }
            allFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }

        // Render member breakdown
        membersContainer.removeAllViews()
        balancesContainer.removeAllViews()

        if (bucket.members.isEmpty()) {
            membersContainer.addView(
                label("No individual members added to ${bucket.name} yet.", 13f, muted, false)
            )
            balancesCard.visibility = View.GONE
        } else {
            val includedCount = includedMembers.size
            val equalFamLevelPaid = if (includedCount > 0) famLevelPaid / includedCount else 0.0
            val equalFamLevelSettledPaid = if (includedCount > 0) famLevelSettledPaid / includedCount else 0.0
            val equalFamLevelSettledReceived = if (includedCount > 0) famLevelSettledReceived / includedCount else 0.0
            val equalOfFamilyShare = if (includedCount > 0) totalFamilyShare / includedCount else 0.0

            val shareNet = linkedMapOf<String, Double>()

            val sortedBucketMembers = ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, bucket.members)
            sortedBucketMembers.forEachIndexed { idx, member ->
                val shownName = ExpenseRowUi.displayMemberName(currentGroup, member)
                val isIncluded = member.includeInFamilySplit
                val paidTotal = (directPaidByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelPaid else 0.0
                val settledPaid = (directSettledPaidByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelSettledPaid else 0.0
                val settledReceived = (directSettledReceivedByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelSettledReceived else 0.0
                val expectedShare = if (isIncluded) equalOfFamilyShare else 0.0
                val shareDelta = if (includedCount > 0) (paidTotal + settledPaid - settledReceived) - expectedShare else 0.0
                shareNet[member.id] = shareDelta

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(9), dp(10), dp(9))
                    background = rounded(Color.rgb(245, 248, 246), 13, line)
                }
                val badge = TextView(this).apply {
                    text = shownName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(if (isIncluded) green else muted)
                    background = rounded(if (isIncluded) Color.rgb(231, 240, 234) else Color.rgb(235, 238, 236), 12)
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))

                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, dp(8), 0)
                }
                col.addView(label(shownName, 14f, ink, true))
                if (isIncluded && includedCount > 0) {
                    col.addView(
                        label(
                            "Share of ₹${formatAmount(totalFamilyShare)}: ₹${formatAmount(equalOfFamilyShare)}",
                            11f,
                            muted,
                            false
                        )
                    )
                } else if (!isIncluded) {
                    col.addView(label("Excluded from within-family split", 11f, muted, false))
                }
                val statusLine = when {
                    includedCount == 0 -> "No included members set" to muted
                    !isIncluded && shareDelta > 0.009 -> "Gets back ₹${formatAmount(shareDelta)}" to green
                    !isIncluded -> "Excluded" to muted
                    shareDelta > 0.009 -> "Gets back ₹${formatAmount(shareDelta)}" to green
                    shareDelta < -0.009 -> "Owes ₹${formatAmount(-shareDelta)}" to oweRed
                    else -> "Settled" to muted
                }
                col.addView(label(statusLine.first, 11.5f, statusLine.second, true))
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (canEditMembers) {
                    row.addView(ImageView(this).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(pencilPath, green))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(7), dp(7), dp(7), dp(7))
                        contentDescription = "Edit $shownName"
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { showEditMemberDialog(member) }
                    }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(6) })
                }
                row.addView(label("₹${formatAmount(paidTotal)}", 14f, ink, true))

                row.isClickable = true
                row.isFocusable = true
                row.setOnClickListener {
                    startActivity(
                        Intent(this, MemberDetailsActivity::class.java)
                            .putExtra(MemberDetailsActivity.EXTRA_GROUP_ID, groupId)
                            .putExtra(MemberDetailsActivity.EXTRA_GROUP_NAME, groupName)
                            .putExtra(MemberDetailsActivity.EXTRA_MEMBER_ID, member.id)
                    )
                }
                membersContainer.addView(row, margins(bottom = if (idx == bucket.members.lastIndex) 0 else 7))
            }

            if (includedCount == 0) {
                balancesCard.visibility = View.VISIBLE
                balancesContainer.addView(
                    label(
                        if (canEditMembers) {
                            "Tap the edit icon next to a member to include them in within-family calculations."
                        } else {
                            "Ask the group owner to include at least one member in within-family calculations."
                        },
                        12.5f,
                        muted,
                        false
                    )
                )
            } else if (includedCount <= 1 && shareNet.values.none { abs(it) > 0.009 }) {
                balancesCard.visibility = View.GONE
            } else {
                balancesCard.visibility = View.VISIBLE
                val otherFamiliesKey = "__other_families__"
                val settlementBalances = LinkedHashMap(shareNet)
                if (abs(familyNet) > 0.009) {
                    settlementBalances[otherFamiliesKey] = -familyNet
                }
                val settlements = computeTransfers(settlementBalances)
                val sectionBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(Color.rgb(235, 243, 238), 12, Color.rgb(203, 224, 211))
                }
                sectionBox.addView(
                    label("SPLIT OF FAMILY SHARE (₹${formatAmount(equalOfFamilyShare)} EACH) · TAP TO SETTLE", 10f, green, true),
                    margins(bottom = 6)
                )
                if (settlements.isEmpty()) {
                    sectionBox.addView(label("All included members are settled.", 12.5f, muted, false))
                } else {
                    settlements.forEachIndexed { idx, (fromId, toId, amt) ->
                        val fromName = if (fromId == otherFamiliesKey) "Other families" else (memberNamesMap[fromId] ?: "Unknown")
                        val toName = if (toId == otherFamiliesKey) "other families" else (memberNamesMap[toId] ?: "Unknown")
                        val verb = if (fromName == "You" || fromId == otherFamiliesKey) "owe" else "owes"
                        val amtColor = if (fromId == otherFamiliesKey) green else oweRed
                        val lineRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(6), dp(6), dp(6), dp(6))
                            background = rounded(Color.WHITE, 10, Color.rgb(212, 226, 217))
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                val settleIntent = Intent(this@FamilyDetailsActivity, SettleUpActivity::class.java)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(SettleUpActivity.EXTRA_SUGGESTED_AMOUNT, amt)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_LABEL, fromName)
                                    .putExtra(SettleUpActivity.EXTRA_TO_LABEL, toName)
                                    .putExtra(SettleUpActivity.EXTRA_EXCLUDE_FAMILY_KEY, bucket.key)
                                if (fromId == otherFamiliesKey) {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_FROM_OTHER_FAMILIES, true)
                                } else {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_FROM_MEMBER_ID, fromId)
                                }
                                if (toId == otherFamiliesKey) {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_TO_OTHER_FAMILIES, true)
                                } else {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_TO_MEMBER_ID, toId)
                                }
                                startActivity(settleIntent)
                            }
                        }
                        lineRow.addView(
                            label("$fromName $verb $toName", 13f, ink, false),
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        )
                        lineRow.addView(label("₹${formatAmount(amt)}", 13f, amtColor, true))
                        lineRow.addView(label(" ›", 14f, green, true))
                        sectionBox.addView(lineRow, margins(bottom = if (idx == settlements.lastIndex) 0 else 5))
                    }
                }
                balancesContainer.addView(sectionBox, margins(bottom = if (abs(familyNet) > 0.009) 10 else 0))

                if (abs(familyNet) > 0.009) {
                    val noteBox = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        background = rounded(Color.rgb(244, 247, 244), 12, line)
                    }
                    val noteText = if (familyNet > 0.009) {
                        "Other families owe ${bucket.name} ₹${formatAmount(familyNet)}. " +
                            "Including that, each included member pays ₹${formatAmount(equalOfFamilyShare)} total."
                    } else {
                        "${bucket.name} owes other families ₹${formatAmount(-familyNet)}. " +
                            "Each included member's total share is ₹${formatAmount(equalOfFamilyShare)}."
                    }
                    noteBox.addView(label(noteText, 12f, ink, false))
                    balancesContainer.addView(noteBox)
                }
            }
        }

        // Render transactions involving this family
        val famTransactions = ExpenseRowUi.groupExpensesForDisplay(filteredExpenses)
            .filter { items ->
                items.any { exp ->
                    exp.paidByMemberId in famTargetIds ||
                        exp.resolvedPayers.any { it.memberId in famTargetIds } ||
                        exp.splitShares.any { it.memberId in famTargetIds }
                }
            }
        txHeadingText.text = if (famTransactions.size == 1) "Family transactions (1)" else "Family transactions (${famTransactions.size})"
        txContainer.removeAllViews()
        if (famTransactions.isEmpty()) {
            val empty = card().apply {
                addView(label("No transactions yet", 15f, ink, true))
                addView(
                    label("Expenses involving ${bucket.name} will appear here.", 13f, muted, false).apply {
                        setPadding(0, dp(4), 0, 0)
                    }
                )
            }
            txContainer.addView(empty)
        } else {
            val showTags = currentGroup?.isPersonal != true &&
                (allMembers.size > 1 || allFamilies.size > 1)
            val familyTagsMap = ExpenseRowUi.buildFamilyNameByTargetId(currentGroup, allMembers, allFamilies)
            famTransactions.forEach { items ->
                val row = ExpenseRowUi.buildTransactionRow(
                    activity = this,
                    items = items,
                    memberNames = memberNamesMap,
                    showMemberTags = showTags,
                    auditSummary = ExpenseRowUi.buildAuditSummaryLine(currentGroup, allMembers, items),
                    targetFamilyNames = familyTagsMap
                ) {
                    ExpenseRowUi.showItemOptions(
                        activity = this,
                        repository = repository,
                        group = currentGroup,
                        groupId = groupId,
                        items = items,
                        memberNames = memberNamesMap,
                        members = allMembers,
                        onChanged = { loadDetails() }
                    )
                }
                txContainer.addView(row, margins(bottom = 9))
            }
        }
    }

    private fun computeTransfers(netById: Map<String, Double>): List<Triple<String, String, Double>> {
        val debtors = netById.filter { it.value < -0.009 }
            .map { it.key to -it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val creditors = netById.filter { it.value > 0.009 }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val transfers = mutableListOf<Triple<String, String, Double>>()
        var di = 0
        var ci = 0
        while (di < debtors.size && ci < creditors.size) {
            val (dId, debt) = debtors[di]
            val (cId, credit) = creditors[ci]
            val amt = minOf(debt, credit)
            if (amt > 0.009) transfers += Triple(dId, cId, amt)
            val newD = debt - amt
            val newC = credit - amt
            if (newD <= 0.009) di++ else debtors[di] = dId to newD
            if (newC <= 0.009) ci++ else creditors[ci] = cId to newC
        }
        return transfers
    }

    private fun showEditMemberDialog(member: GroupMember) {
        if (!canEditMembers) return
        val isSelf = ExpenseRowUi.isCurrentUser(currentGroup, member)
        val nameInput = input(
            "Name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        ).apply { setText(member.name) }
        val phoneInput = input(
            "Phone number (optional)",
            InputType.TYPE_CLASS_PHONE
        ).apply { member.phone?.let { setText(it) } }
        val emailInput = input(
            "Email address (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        ).apply { member.email?.let { setText(it) } }
        val includeCheck = CheckBox(this).apply {
            text = "Include in within-family calculations"
            textSize = 13.5f
            setTextColor(ink)
            buttonTintList = ColorStateList.valueOf(green)
            isChecked = member.includeInFamilySplit
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            if (!member.family.isNullOrBlank()) {
                addView(label("Family: ${member.family} (1:1 inside)", 12f, green, true), margins(bottom = 8))
            }
            addView(nameInput, margins(bottom = 8))
            if (!isSelf) {
                addView(phoneInput, margins(bottom = 8))
                addView(emailInput, margins(bottom = 8))
            }
            addView(includeCheck, matchWrap())
            addView(
                label(
                    "Uncheck for kids or dependents who shouldn't owe a share inside the family.",
                    11.5f,
                    muted,
                    false
                ).apply { setPadding(dp(32), 0, 0, 0) },
                matchWrap()
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isSelf) "Edit my name" else "Edit person")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val newName = nameInput.text.toString().trim()
                val newPhone = if (isSelf) member.phone.orEmpty() else phoneInput.text.toString().trim()
                val newEmail = if (isSelf) member.email.orEmpty() else emailInput.text.toString().trim()
                val nameExists = allMembers.any {
                    it.id != member.id && it.name.trim().equals(newName, ignoreCase = true)
                }
                val phoneExists = !isSelf && newPhone.isNotBlank() && allMembers.any {
                    it.id != member.id && it.phone?.trim() == newPhone
                }
                val emailExists = !isSelf && newEmail.isNotBlank() && allMembers.any {
                    it.id != member.id && it.email?.trim()?.equals(newEmail, ignoreCase = true) == true
                }
                when {
                    newName.isBlank() -> nameInput.error = "Enter a name"
                    newName.length > 80 -> nameInput.error = "Name must be 80 characters or fewer"
                    nameExists -> nameInput.error = "That name is already in this group"
                    !isSelf && newPhone.length > 24 -> phoneInput.error = "Phone number must be 24 characters or fewer"
                    phoneExists -> phoneInput.error = "This phone number is already in the group"
                    !isSelf && newEmail.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(newEmail).matches() ->
                        emailInput.error = "Enter a valid email address"
                    emailExists -> emailInput.error = "This email is already in the group"
                    else -> {
                        saveButton.isEnabled = false
                        val emailChanged = !isSelf && newEmail.isNotBlank() &&
                            !newEmail.equals(member.email.orEmpty(), ignoreCase = true)
                        repository.updateMember(
                            groupId = groupId,
                            member = member,
                            newName = newName,
                            newEmail = if (isSelf) member.email else newEmail.ifBlank { null },
                            newPhone = if (isSelf) member.phone else newPhone.ifBlank { null },
                            newFamilyId = member.familyId,
                            newFamily = member.family,
                            newSplitRatio = 1.0,
                            newIncludeInFamilySplit = includeCheck.isChecked
                        ) { result ->
                            if (isFinishing || isDestroyed) return@updateMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadDetails()
                                if (emailChanged && InviteEmailClient.isConfigured(this)) {
                                    Toast.makeText(this, "Person updated. Sending invite email…", Toast.LENGTH_SHORT).show()
                                    InviteEmailClient.sendInvite(
                                        context = this,
                                        to = newEmail,
                                        nickname = newName,
                                        groupName = groupName
                                    ) { sendResult ->
                                        if (isFinishing || isDestroyed) return@sendInvite
                                        sendResult.onSuccess {
                                            Toast.makeText(this, "Invite email sent to $newEmail", Toast.LENGTH_LONG).show()
                                        }.onFailure { err ->
                                            Log.w("FamilyDetails", "Invite email failed", err)
                                            Toast.makeText(this, "Updated, but invite email couldn't be sent.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                } else {
                                    Toast.makeText(this, "Person updated", Toast.LENGTH_SHORT).show()
                                }
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("FamilyDetails", "Could not update member", error)
                                Toast.makeText(this, "Couldn't update this person.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun input(hintText: String, inputTypeValue: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeValue
        textSize = 14f
        setTextColor(ink)
        setHintTextColor(muted)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = rounded(Color.rgb(248, 250, 249), 12, line)
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.getDefault(), "%,.2f", amount)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(Color.WHITE, 20, line)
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
