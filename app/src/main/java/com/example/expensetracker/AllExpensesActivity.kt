package com.example.expensetracker

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Locale

class AllExpensesActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
    }

    private var groupId: String = ""
    private var groupName: String = ""
    private var currentGroup: ExpenseGroup? = null
    private var allFamilies: List<GroupFamily> = emptyList()
    private var allMembers: List<GroupMember> = emptyList()
    private var allExpenses: List<Expense> = emptyList()
    private var activeFilter: ExpenseDateFilter.Filter = ExpenseDateFilter.Filter()
    private lateinit var filterBar: ExpenseDateFilter.FilterBarController
    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var subtitleText: TextView
    private lateinit var listContainer: LinearLayout
    private var screenCreated = false

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        activeFilter = ExpenseDateFilter.fromIntent(intent)
        if (groupId.isBlank()) {
            finish()
            return
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        showLoadingScreen()
        loadTransactions()
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (screenCreated) {
            loadTransactions()
        }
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
            setBackgroundColor(canvas)
            addView(label("Loading transactions…", 15f, muted, false))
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
            setPadding(dp(22), dp(36), dp(22), dp(30))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = "‹"
            textSize = 30f
            setTextColor(green)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(231, 240, 234), 16)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = "Back to group"
            setOnClickListener { finish() }
        })
        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleStack.addView(label("All Expenses", 22f, ink, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        subtitleText = label(groupName, 13f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleStack.addView(subtitleText)
        topRow.addView(titleStack, LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        ).apply {
            marginStart = dp(14)
        })
        content.addView(topRow, margins(bottom = 14))

        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            renderTransactions(allMembers, allExpenses)
        }
        filterBar.render(activeFilter)
        content.addView(filterContainer, margins(bottom = 14))

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(listContainer)

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun loadTransactions() {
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
                if (!screenCreated) {
                    createScreen()
                    screenCreated = true
                }
                renderTransactions(details.members, details.expenses, details.families)
            }.onFailure { error ->
                Log.w("AllExpensesActivity", "Could not load transactions", error)
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "Couldn't load transactions.",
                    Toast.LENGTH_LONG
                ).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun renderTransactions(
        members: List<GroupMember>,
        expenses: List<Expense>,
        families: List<GroupFamily> = allFamilies
    ) {
        allMembers = members
        allFamilies = families
        allExpenses = expenses
        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(expenses, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
        }
        filterBar.render(activeFilter, expenses)
        val filtered = ExpenseDateFilter.filterExpenses(expenses, activeFilter)
        val memberNames = buildMap {
            members.forEach { member ->
                put(member.id, ExpenseRowUi.displayMemberName(currentGroup, member))
            }
            families.forEach { fam ->
                put(MultiFamilyHelper.familyTargetId(fam.id), fam.name)
            }
        }
        val displayItems = ExpenseRowUi.groupExpensesForDisplay(filtered)
        val countLabel = if (displayItems.size == 1) "1 transaction" else "${displayItems.size} transactions"
        val periodLabel = activeFilter.displayLabel()
        subtitleText.text = listOf(groupName.ifBlank { null }, periodLabel, countLabel)
            .filterNotNull()
            .joinToString(" · ")

        listContainer.removeAllViews()
        if (displayItems.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(17), dp(22), dp(17), dp(22))
                background = rounded(Color.WHITE, 20, line)
                addView(label("Nothing here yet", 16f, ink, true))
                addView(label("Your saved expenses will appear here.", 13f, muted, false).apply {
                    setPadding(0, dp(5), 0, 0)
                })
            }
            listContainer.addView(empty)
        } else {
            val monthKeyFormat = SimpleDateFormat("yyyy-MM", Locale.US)
            val monthLabelFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            val groupedByMonth = displayItems
                .groupBy { items ->
                    val rawDate = items.first().date.trim()
                    if (Regex("^\\d{4}-\\d{2}").containsMatchIn(rawDate)) {
                        rawDate.take(7)
                    } else {
                        monthKeyFormat.format(ExpenseDateTime.parseToCalendar(rawDate).time)
                    }
                }
                .entries
                .sortedByDescending { it.key }

            groupedByMonth.forEachIndexed { sectionIndex, (monthKey, monthItems) ->
                val monthTitle = runCatching {
                    val parsed = monthKeyFormat.parse(monthKey)
                    if (parsed != null) monthLabelFormat.format(parsed) else monthKey
                }.getOrDefault(monthKey)
                val monthTotal = monthItems.sumOf { items ->
                    if (items.size > 1) items.sumOf { it.amount } else items.first().amount
                }

                val sectionHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), 0, dp(4), dp(8))
                }
                sectionHeader.addView(
                    label(monthTitle, 15f, green, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                sectionHeader.addView(
                    label("₹${String.format(Locale.getDefault(), "%,.2f", monthTotal)}", 13f, muted, true)
                )
                listContainer.addView(
                    sectionHeader,
                    margins(top = if (sectionIndex == 0) 0 else 14)
                )

                val familyTagsMap = ExpenseRowUi.buildFamilyNameByTargetId(currentGroup, members, families)
                monthItems.forEach { item ->
                    val row = ExpenseRowUi.buildTransactionRow(
                        activity = this,
                        items = item,
                        memberNames = memberNames,
                        showMemberTags = currentGroup?.isPersonal != true &&
                            (members.size > 1 || (currentGroup?.isMultiFamily == true && families.size > 1)),
                        auditSummary = ExpenseRowUi.buildAuditSummaryLine(currentGroup, members, item),
                        targetFamilyNames = familyTagsMap
                    ) {
                        ExpenseRowUi.showItemOptions(
                            activity = this,
                            repository = repository,
                            group = currentGroup,
                            groupId = groupId,
                            items = item,
                            memberNames = memberNames,
                            members = members,
                            onChanged = { loadTransactions() }
                        )
                    }
                    listContainer.addView(row, margins(bottom = 9))
                }
            }
        }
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
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
