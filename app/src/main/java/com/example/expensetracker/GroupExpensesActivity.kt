package com.example.expensetracker

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale
import java.util.concurrent.Executors

class GroupExpensesActivity : AppCompatActivity() {
    private var groupId: String = ""
    private var currentGroup: ExpenseGroup? = null
    private lateinit var groupName: String
    private var isPersonalGroup = false
    private var canDeleteGroup = false
    private var canViewActivity = false
    private var activityIconButton: ImageView? = null

    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
    }
    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var membersContainer: LinearLayout
    private var members: List<GroupMember> = emptyList()
    private var families: List<GroupFamily> = emptyList()
    private val expandedFamilyKeys = mutableSetOf<String>()
    private var allExpenses: List<Expense> = emptyList()
    private var activeFilter: ExpenseDateFilter.Filter = ExpenseDateFilter.Filter()
    private lateinit var filterBar: ExpenseDateFilter.FilterBarController
    private var memberNames: Map<String, String> = emptyMap()
    private val exportExecutor = Executors.newSingleThreadExecutor()
    private var pendingExportFileName: String = ""
    private var pendingExportExpenses: List<Expense>? = null
    private var pendingDeleteAfterExport: Boolean = false
    private val createExcelLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        val deleteAfter = pendingDeleteAfterExport
        val expensesSnapshot = pendingExportExpenses
        pendingDeleteAfterExport = false
        pendingExportExpenses = null
        if (uri != null) {
            writeExcelToUri(uri, pendingExportFileName, expensesSnapshot, deleteAfter)
        }
    }
    private lateinit var groupTitleText: TextView
    private lateinit var summaryText: TextView
    private lateinit var summaryPeriod: TextView
    private lateinit var categoryBreakdown: LinearLayout
    private lateinit var expenseList: LinearLayout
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
        if (groupId.isBlank()) {
            finish()
            return
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        showLoadingScreen()
        loadGroupDetails(initialLoad = true)
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (screenCreated) {
            loadGroupDetails(initialLoad = false)
        }
    }

    private fun showLoadingScreen() {
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(canvas)
            addView(label("Loading group…", 15f, muted, false))
        }
        setContentView(loading)
    }

    private fun loadGroupDetails(initialLoad: Boolean) {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    Toast.makeText(this, "This group no longer exists.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                val selectedGroup = details.group
                if (selectedGroup.isPersonal && selectedGroup.ownerUid != currentUser.uid) {
                    finish()
                    return@onSuccess
                }
                currentGroup = selectedGroup
                groupName = selectedGroup.name
                isPersonalGroup = selectedGroup.isPersonal
                canDeleteGroup = !selectedGroup.isPersonal && selectedGroup.ownerUid == currentUser.uid
                canViewActivity = ExpenseRowUi.canViewActivity(selectedGroup)
                families = details.families
                if (!screenCreated) {
                    createScreen()
                    screenCreated = true
                }
                renderDetails(details.members, details.expenses)
                if (initialLoad) {
                    repository.linkMemberAndExpensesToUser(
                        group = selectedGroup,
                        userUid = currentUser.uid,
                        displayName = currentUser.displayName,
                        email = currentUser.email,
                        members = details.members,
                        expenses = details.expenses
                    ) { migrated ->
                        if (migrated && !isFinishing && !isDestroyed) {
                            loadGroupDetails(initialLoad = false)
                        }
                    }
                }
            }.onFailure { error ->
                Log.w("GroupExpenses", "Could not load group details", error)
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "Couldn't load group from Firestore.",
                    Toast.LENGTH_LONG
                ).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun requireVerifiedSession(): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.isEmailVerified == true) return true
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun showEditGroupNameDialog() {
        if (!canDeleteGroup) return
        val nameInput = input(
            "Group name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        ).apply {
            setText(groupName)
            setSelection(text.length)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit group name")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val updated = nameInput.text.toString().trim()
                when {
                    updated.isBlank() -> nameInput.error = "Enter a group name"
                    updated.length > 120 -> nameInput.error = "Name must be 120 characters or fewer"
                    updated == groupName -> dialog.dismiss()
                    else -> {
                        saveButton.isEnabled = false
                        repository.updateGroupName(groupId, updated) { result ->
                            if (isFinishing || isDestroyed) return@updateGroupName
                            result.onSuccess {
                                groupName = updated
                                currentGroup = currentGroup?.copy(name = updated)
                                groupTitleText.text = updated
                                dialog.dismiss()
                                Toast.makeText(this, "Group name updated", Toast.LENGTH_SHORT).show()
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("GroupExpenses", "Could not rename group", error)
                                Toast.makeText(
                                    this,
                                    error.localizedMessage ?: "Couldn't update group name.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun confirmDeleteGroup() {
        if (!canDeleteGroup) return
        val totalCount = ExpenseRowUi.groupExpensesForDisplay(allExpenses).size
        if (totalCount == 0) {
            AlertDialog.Builder(this)
                .setTitle("Delete group?")
                .setMessage("Delete $groupName and all of its members? This can't be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ -> performDeleteGroup(savedFileName = null) }
                .show()
            return
        }

        val txLabel = if (totalCount == 1) "1 expense" else "$totalCount expenses"
        AlertDialog.Builder(this)
            .setTitle("Delete $groupName?")
            .setMessage(
                "$txLabel will be permanently deleted.\n\n" +
                    "Would you like to download all expenses as an Excel (.xlsx) report before deleting?"
            )
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Skip & Delete") { _, _ ->
                performDeleteGroup(savedFileName = null)
            }
            .setPositiveButton("Download & Delete") { _, _ ->
                startExcelExport(
                    expensesToExport = allExpenses.toList(),
                    deleteAfterSuccess = true
                )
            }
            .show()
    }

    private fun performDeleteGroup(savedFileName: String?) {
        repository.deleteGroup(groupId) { result ->
            if (isFinishing || isDestroyed) return@deleteGroup
            result.onSuccess {
                val msg = if (savedFileName != null) {
                    "Saved $savedFileName to Downloads and deleted group"
                } else {
                    "Group deleted"
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                finish()
            }.onFailure { error ->
                Log.w("GroupExpenses", "Could not delete group", error)
                val msg = if (savedFileName != null) {
                    "Excel saved to Downloads, but couldn't delete this group."
                } else {
                    "Couldn't delete this group"
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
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
            contentDescription = "Back to groups"
            setOnClickListener { finish() }
        })
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (canDeleteGroup) {
                isClickable = true
                isFocusable = true
                contentDescription = "Edit group name"
                setOnClickListener { showEditGroupNameDialog() }
            }
        }
        groupTitleText = label(groupName, 22f, ink, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            val reserved = (if (canDeleteGroup) 245 else 145) + (if (canViewActivity) 52 else 0)
            maxWidth = (resources.displayMetrics.widthPixels - dp(reserved)).coerceAtLeast(dp(72))
        }
        titleRow.addView(
            groupTitleText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        if (canDeleteGroup) {
            titleRow.addView(
                ImageView(this).apply {
                    setImageDrawable(
                        ExpenseSubcategories.iconDrawable(
                            "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9",
                            green
                        )
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    marginStart = dp(6)
                }
            )
        }
        topRow.addView(
            titleRow,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
                marginEnd = dp(4)
            }
        )
        activityIconButton = ImageView(this).apply {
            setImageDrawable(
                ExpenseSubcategories.iconDrawable(
                    "M12,8V12L15,14M3,12A9,9 0 1,0 5.64,5.64L3,8M3,3V8H8",
                    green
                )
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = rounded(Color.rgb(231, 240, 234), 14)
            contentDescription = "View expense activity"
            isClickable = true
            isFocusable = true
            visibility = if (canViewActivity) View.VISIBLE else View.GONE
            setOnClickListener {
                startActivity(
                    Intent(this@GroupExpensesActivity, GroupActivityLogActivity::class.java)
                        .putExtra(GroupActivityLogActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(GroupActivityLogActivity.EXTRA_GROUP_NAME, groupName)
                )
            }
        }
        topRow.addView(activityIconButton, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            marginStart = dp(8)
        })
        topRow.addView(ImageView(this).apply {
            setImageDrawable(
                ExpenseSubcategories.iconDrawable(
                    "M12,3V15M7,10L12,15L17,10M4,17V19A2,2 0 0,0 6,21H18A2,2 0 0,0 20,19V17",
                    green
                )
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = rounded(Color.rgb(231, 240, 234), 14)
            contentDescription = "Download Excel report"
            isClickable = true
            isFocusable = true
            setOnClickListener { promptExcelExport() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            marginStart = dp(8)
        })
        if (canDeleteGroup) {
            topRow.addView(TextView(this).apply {
                text = "Delete"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(176, 49, 57))
                gravity = Gravity.CENTER
                background = rounded(Color.WHITE, 12, Color.rgb(239, 205, 207))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                contentDescription = "Delete group"
                setOnClickListener { confirmDeleteGroup() }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(44)
            ).apply {
                marginStart = dp(8)
            })
        }
        content.addView(topRow, margins(bottom = 22))

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(20))
            background = rounded(green, 24)
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(label("TOTAL SPENT", 12f, Color.rgb(200, 220, 207), true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        summaryPeriod = label("", 13f, Color.rgb(223, 236, 226), false)
        heroTop.addView(summaryPeriod)
        hero.addView(heroTop)
        summaryText = label("₹0.00", 34f, Color.WHITE, true).apply {
            setPadding(0, dp(11), 0, dp(4))
        }
        hero.addView(summaryText)
        hero.addView(label("Recorded expenses for selected period", 14f, Color.rgb(210, 228, 215), false))
        content.addView(hero, margins(bottom = 12))

        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            renderDetails(members, allExpenses)
        }
        filterBar.render(activeFilter)
        content.addView(filterContainer, margins(bottom = 14))

        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true
        val addExpenseButton = Button(this).apply {
            text = "Add Expense"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { openAddExpenseScreen() }
        }
        if (isMultiFamilyGroup) {
            content.addView(addExpenseButton, margins(bottom = 14))
        }

        val peopleCard = card()
        val peopleHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        peopleHeading.addView(
            label(if (isMultiFamilyGroup) "Families" else "People", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        peopleHeading.addView(TextView(this).apply {
            text = if (isMultiFamilyGroup) "+ Add family" else "+ Add person"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(green)
            setPadding(dp(8), dp(5), dp(4), dp(5))
            visibility = if (canDeleteGroup) View.VISIBLE else View.GONE
            setOnClickListener {
                if (isMultiFamilyGroup) showAddFamilyDialog() else showAddMemberDialog()
            }
        })
        peopleCard.addView(peopleHeading)
        peopleCard.addView(label(
            when {
                isPersonalGroup -> "Only you can add expenses to this personal group."
                isMultiFamilyGroup -> "Within a family, members split 1:1. Family ratio defaults to strength (editable)."
                else -> "Tap a person to view their expenses, or use the edit icon."
            },
            12f,
            muted,
            false
        ).apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        peopleCard.addView(membersContainer)
        content.addView(peopleCard, margins(bottom = 14))

        if (!isMultiFamilyGroup) {
            content.addView(addExpenseButton, margins(bottom = 14))
        }

        val breakdownCard = card().apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Open category pie charts"
            setOnClickListener {
                startActivity(
                    Intent(this@GroupExpensesActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
                        .let { activeFilter.putIntoIntent(it) }
                )
            }
        }
        val breakdownHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        breakdownHeading.addView(label("Spending by category", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        breakdownHeading.addView(label("Charts ›", 12f, green, true))
        breakdownCard.addView(breakdownHeading)
        categoryBreakdown = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        breakdownCard.addView(categoryBreakdown)
        content.addView(breakdownCard, margins(bottom = 24))

        val expensesHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        expensesHeading.addView(label("Recent expenses", 19f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        expensesHeading.addView(label("Tap to edit", 12f, muted, false))
        content.addView(expensesHeading, margins(bottom = 12))
        expenseList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(expenseList)

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun renderMembers(loadedMembers: List<GroupMember>, expenses: List<Expense>) {
        members = loadedMembers
        val memberNamesMap = buildMap {
            loadedMembers.forEach { member ->
                put(member.id, displayMemberName(member))
            }
            families.forEach { fam ->
                put(MultiFamilyHelper.familyTargetId(fam.id), fam.name)
            }
        }
        memberNames = memberNamesMap
        val (splitNetByMember, settlements) = if (isPersonalGroup) {
            emptyMap<String, Double>() to emptyList()
        } else {
            ExpenseExcelExporter.computeSplitBalances(expenses)
        }
        val oweRed = Color.rgb(176, 49, 57)

        membersContainer.removeAllViews()
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true
        val pencilPath = "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"

        fun buildMemberRow(member: GroupMember): LinearLayout {
            val missingEmail = !isPersonalGroup && member.email.isNullOrBlank()
            val isGroupOwnerMember = !isPersonalGroup && currentGroup != null && (
                member.userUid == currentGroup?.ownerUid ||
                    member.id == currentGroup?.ownerUid ||
                    member.id == "owner"
                )
            val ownerAccent = Color.rgb(34, 88, 128)
            val shownName = displayMemberName(member)
            val displayLabel = if (isGroupOwnerMember) "$shownName (owner)" else shownName
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = rounded(Color.WHITE, 13, line)
            }
            val badge = TextView(this).apply {
                text = shownName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (isGroupOwnerMember) ownerAccent else green)
                background = rounded(
                    if (isGroupOwnerMember) Color.rgb(228, 238, 248) else Color.rgb(231, 240, 234),
                    12
                )
            }
            row.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))
            val nameColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, dp(8), 0)
            }
            nameColumn.addView(label(displayLabel, 14f, if (isGroupOwnerMember) ownerAccent else ink, true))
            if (isMultiFamilyGroup && !member.includeInFamilySplit) {
                nameColumn.addView(label("Excluded from family split", 11f, muted, false))
            }
            if (missingEmail && !member.phone.isNullOrBlank()) {
                nameColumn.addView(label(member.phone, 11f, muted, false))
            }
            if (!isMultiFamilyGroup) {
                val net = splitNetByMember[member.id] ?: 0.0
                if (net < -0.009) {
                    nameColumn.addView(label("Owes ₹${formatAmount(-net)}", 11f, oweRed, true))
                } else if (net > 0.009) {
                    nameColumn.addView(label("Gets back ₹${formatAmount(net)}", 11f, green, true))
                }
            }
            row.addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (canDeleteGroup) {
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
            val paidForPeriod = expenses.sumOf { exp ->
                if (exp.isSettlement) 0.0
                else exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
            }
            row.addView(label("₹${formatAmount(paidForPeriod)}", 14f, ink, true))
            row.isClickable = true
            row.isFocusable = true
            row.setOnClickListener {
                startActivity(
                    Intent(this@GroupExpensesActivity, MemberDetailsActivity::class.java)
                        .putExtra(MemberDetailsActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(MemberDetailsActivity.EXTRA_GROUP_NAME, groupName)
                        .putExtra(MemberDetailsActivity.EXTRA_MEMBER_ID, member.id)
                )
            }
            return row
        }

        if (isMultiFamilyGroup) {
            val buckets = ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(
                currentGroup,
                MultiFamilyHelper.buildFamilyBuckets(families, members, includeEmptyFamilies = true)
            )
            val (familySummaries, familySettlements) =
                ExpenseExcelExporter.computeFamilyBalances(members, expenses, memberNamesMap, families)
            val summaryByName = familySummaries.associateBy { it.familyName }

            if (buckets.isEmpty()) {
                membersContainer.addView(label("Tap + Add family to create your first family.", 13f, muted, false))
            } else {
                data class FamilyCardViews(
                    val key: String,
                    val name: String,
                    val toggleBtn: ImageView,
                    val membersBody: LinearLayout,
                    val famHeader: LinearLayout,
                    val headerLp: LinearLayout.LayoutParams
                )
                val familyCardViews = mutableListOf<FamilyCardViews>()

                val toggleAllRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                }
                val toggleAllBtn = TextView(this).apply {
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(green)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = rounded(Color.rgb(231, 240, 234), 10)
                    isClickable = true
                    isFocusable = true
                }
                fun updateToggleAllLabel() {
                    val allExpanded = buckets.isNotEmpty() && buckets.all { it.key in expandedFamilyKeys }
                    toggleAllBtn.text = if (allExpanded) "Collapse all" else "Expand all"
                }
                fun applyCardState(cv: FamilyCardViews, expanded: Boolean, animate: Boolean) {
                    val targetRotation = if (expanded) 0f else -90f
                    if (animate) {
                        cv.toggleBtn.animate().rotation(targetRotation).setDuration(150L).start()
                    } else {
                        cv.toggleBtn.rotation = targetRotation
                    }
                    cv.toggleBtn.contentDescription =
                        if (expanded) "Collapse ${cv.name}" else "Expand ${cv.name}"
                    cv.membersBody.visibility = if (expanded) View.VISIBLE else View.GONE
                    cv.headerLp.bottomMargin = if (expanded) dp(8) else 0
                    cv.famHeader.layoutParams = cv.headerLp
                }
                updateToggleAllLabel()
                toggleAllBtn.setOnClickListener {
                    val shouldExpand = !buckets.all { it.key in expandedFamilyKeys }
                    if (shouldExpand) {
                        expandedFamilyKeys.addAll(buckets.map { it.key })
                    } else {
                        expandedFamilyKeys.clear()
                    }
                    familyCardViews.forEach { cv -> applyCardState(cv, shouldExpand, animate = true) }
                    updateToggleAllLabel()
                }
                toggleAllRow.addView(toggleAllBtn)
                membersContainer.addView(toggleAllRow, margins(bottom = 8))

                buckets.forEachIndexed { bIdx, bucket ->
                    val famCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(9), dp(9), dp(9), dp(9))
                        background = rounded(Color.rgb(245, 248, 246), 14, Color.rgb(212, 226, 217))
                    }
                    val famHeader = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val isCollapsed = bucket.key !in expandedFamilyKeys
                    val chevronPath = "M6,9L12,15L18,9"
                    val toggleBtn = ImageView(this).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(chevronPath, muted))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(4), dp(6), dp(4), dp(6))
                        rotation = if (isCollapsed) -90f else 0f
                        contentDescription = if (isCollapsed) "Expand ${bucket.name}" else "Collapse ${bucket.name}"
                        isClickable = true
                        isFocusable = true
                    }
                    famHeader.addView(toggleBtn, LinearLayout.LayoutParams(dp(22), dp(26)).apply { marginEnd = dp(2) })

                    val famTitleCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            startActivity(
                                Intent(this@GroupExpensesActivity, FamilyDetailsActivity::class.java)
                                    .putExtra(FamilyDetailsActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(FamilyDetailsActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(FamilyDetailsActivity.EXTRA_FAMILY_KEY, bucket.key)
                                    .putExtra(FamilyDetailsActivity.EXTRA_FAMILY_NAME, bucket.name)
                            )
                        }
                    }
                    famTitleCol.addView(label("${bucket.name} ›", 14.5f, ink, true))
                    val ratioTag = if (bucket.isCustomRatio) {
                        "Ratio ${MultiFamilyHelper.formatRatioShort(bucket.effectiveRatio)} (custom)"
                    } else {
                        "Ratio ${MultiFamilyHelper.formatRatioShort(bucket.effectiveRatio)} (auto)"
                    }
                    val countTag = "${bucket.members.size} ${if (bucket.members.size == 1) "member" else "members"}"
                    famTitleCol.addView(label("$countTag · $ratioTag", 11f, muted, false))
                    val fSum = summaryByName[bucket.name]
                    if (fSum != null) {
                        when {
                            fSum.netBalance < -0.009 -> famTitleCol.addView(
                                label("Family owes ₹${formatAmount(-fSum.netBalance)}", 11f, oweRed, true)
                            )
                            fSum.netBalance > 0.009 -> famTitleCol.addView(
                                label("Family gets back ₹${formatAmount(fSum.netBalance)}", 11f, green, true)
                            )
                        }
                    }
                    famHeader.addView(famTitleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    if (canDeleteGroup) {
                        famHeader.addView(ImageView(this).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(pencilPath, green))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setPadding(dp(6), dp(6), dp(6), dp(6))
                            contentDescription = "Edit ${bucket.name}"
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                showEditFamilyDialog(bucket.family, bucket.name, bucket.members)
                            }
                        }, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(2) })
                    }
                    if (canDeleteGroup) {
                        famHeader.addView(TextView(this).apply {
                            text = "+ Member"
                            textSize = 11f
                            typeface = Typeface.DEFAULT_BOLD
                            setTextColor(green)
                            setPadding(dp(6), dp(4), dp(6), dp(4))
                            background = rounded(Color.rgb(231, 240, 234), 10)
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                val linkedName = if (bucket.family != null || !bucket.key.startsWith("unassigned_")) {
                                    bucket.name
                                } else {
                                    null
                                }
                                showAddMemberDialog(
                                    preselectedFamilyId = bucket.family?.id,
                                    preselectedFamilyName = linkedName
                                )
                            }
                        }, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(6) })
                    }
                    val famPaid = fSum?.totalPaid ?: bucket.members.sumOf { m ->
                        expenses.sumOf { exp ->
                            if (exp.isSettlement) 0.0
                            else exp.resolvedPayers.filter { it.memberId == m.id }.sumOf { it.amount }
                        }
                    }
                    famHeader.addView(label("₹${formatAmount(famPaid)}", 14f, ink, true))
                    val headerLp = margins(bottom = if (isCollapsed) 0 else 8)
                    famCard.addView(famHeader, headerLp)

                    val membersBody = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        visibility = if (isCollapsed) View.GONE else View.VISIBLE
                    }
                    if (bucket.members.isEmpty()) {
                        membersBody.addView(label("No members yet — tap + Member to add.", 12f, muted, false))
                    } else {
                        bucket.members.forEachIndexed { mIdx, member ->
                            membersBody.addView(
                                buildMemberRow(member),
                                margins(bottom = if (mIdx == bucket.members.lastIndex) 0 else 5)
                            )
                        }
                    }
                    famCard.addView(membersBody)

                    val cardViews = FamilyCardViews(bucket.key, bucket.name, toggleBtn, membersBody, famHeader, headerLp)
                    familyCardViews += cardViews

                    toggleBtn.setOnClickListener {
                        val nowExpanded = if (bucket.key in expandedFamilyKeys) {
                            expandedFamilyKeys.remove(bucket.key)
                            false
                        } else {
                            expandedFamilyKeys.add(bucket.key)
                            true
                        }
                        applyCardState(cardViews, nowExpanded, animate = true)
                        updateToggleAllLabel()
                    }

                    membersContainer.addView(
                        famCard,
                        margins(bottom = if (bIdx == buckets.lastIndex) 0 else 9)
                    )
                }
            }

            if (familySettlements.isNotEmpty()) {
                val bucketByDisplayName = buckets.associateBy { bucket ->
                    if (bucket.family == null && bucket.key.startsWith("unassigned_")) {
                        bucket.members.firstOrNull()?.let { memberNamesMap[it.id] ?: it.name } ?: bucket.name
                    } else {
                        bucket.name
                    }
                }
                val familyBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(Color.rgb(235, 243, 238), 12, Color.rgb(203, 224, 211))
                }
                familyBox.addView(label("FAMILY BALANCES · TAP TO SETTLE", 10.5f, green, true), margins(bottom = 6))
                familySettlements.forEachIndexed { idx, fs ->
                    val fromBucket = bucketByDisplayName[fs.fromFamily]
                    val toBucket = bucketByDisplayName[fs.toFamily]
                    val lineRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        background = rounded(Color.WHITE, 10, Color.rgb(212, 226, 217))
                        isClickable = fromBucket != null && toBucket != null
                        isFocusable = fromBucket != null && toBucket != null
                        setOnClickListener {
                            if (fromBucket == null || toBucket == null) return@setOnClickListener
                            startActivity(
                                Intent(this@GroupExpensesActivity, SettleUpActivity::class.java)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(SettleUpActivity.EXTRA_SUGGESTED_AMOUNT, fs.amount)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_LABEL, fs.fromFamily)
                                    .putExtra(SettleUpActivity.EXTRA_TO_LABEL, fs.toFamily)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_FAMILY_KEY, fromBucket.key)
                                    .putExtra(SettleUpActivity.EXTRA_TO_FAMILY_KEY, toBucket.key)
                            )
                        }
                    }
                    lineRow.addView(
                        label("${fs.fromFamily} owes ${fs.toFamily}", 13f, ink, false),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    lineRow.addView(label("₹${formatAmount(fs.amount)}", 13f, oweRed, true))
                    lineRow.addView(label(" ›", 14f, green, true))
                    familyBox.addView(
                        lineRow,
                        margins(bottom = if (idx == familySettlements.lastIndex) 0 else 5)
                    )
                }
                membersContainer.addView(familyBox, margins(top = 8))
            }
        } else if (members.isEmpty()) {
            membersContainer.addView(label("Add people to track who paid.", 13f, muted, false))
        } else {
            ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, members).forEach { member ->
                membersContainer.addView(buildMemberRow(member), margins(bottom = 5))
            }
            if (settlements.isNotEmpty()) {
                val summaryBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(Color.rgb(244, 247, 244), 12, line)
                }
                summaryBox.addView(label("SPLIT BALANCES · TAP TO SETTLE", 10.5f, muted, true), margins(bottom = 6))
                settlements.forEachIndexed { index, settlement ->
                    val fromName = memberNamesMap[settlement.fromMemberId] ?: "Unknown"
                    val toName = memberNamesMap[settlement.toMemberId] ?: "Unknown"
                    val lineRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        background = rounded(Color.WHITE, 10, line)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            startActivity(
                                Intent(this@GroupExpensesActivity, SettleUpActivity::class.java)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(SettleUpActivity.EXTRA_SUGGESTED_AMOUNT, settlement.amount)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_LABEL, fromName)
                                    .putExtra(SettleUpActivity.EXTRA_TO_LABEL, toName)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_MEMBER_ID, settlement.fromMemberId)
                                    .putExtra(SettleUpActivity.EXTRA_TO_MEMBER_ID, settlement.toMemberId)
                            )
                        }
                    }
                    val verb = if (fromName == "You") "owe" else "owes"
                    lineRow.addView(
                        label("$fromName $verb $toName", 13f, ink, false),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    lineRow.addView(label("₹${formatAmount(settlement.amount)}", 13f, oweRed, true))
                    lineRow.addView(label(" ›", 14f, green, true))
                    summaryBox.addView(
                        lineRow,
                        margins(bottom = if (index == settlements.lastIndex) 0 else 5)
                    )
                }
                membersContainer.addView(summaryBox, margins(top = 8))
            }
        }
    }

    private fun isCurrentUser(member: GroupMember): Boolean {
        val user = FirebaseAuth.getInstance().currentUser ?: return false
        return member.userUid == user.uid ||
            member.id == user.uid ||
            member.email?.equals(user.email, ignoreCase = true) == true ||
            (member.id == "owner" && currentGroup?.ownerUid == user.uid)
    }

    private fun displayMemberName(member: GroupMember): String =
        if (isCurrentUser(member)) "You" else member.name

    private fun showAddFamilyDialog() {
        if (isPersonalGroup || !canDeleteGroup) return
        val nameInput = input(
            "Family name (e.g. Rao Family)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val ratioInput = input(
            "Auto (member count)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, margins(bottom = 10))
            addView(label("Custom ratio (optional — leave blank to use family strength)", 12f, muted, false), margins(bottom = 4))
            addView(ratioInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Add family")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add", null)
            .create()
        dialog.setOnShowListener {
            val addBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            addBtn.setOnClickListener {
                val famName = nameInput.text.toString().trim()
                val ratioRaw = ratioInput.text.toString().trim()
                val ratioVal = if (ratioRaw.isEmpty()) null else ratioRaw.toDoubleOrNull()
                val exists = families.any { it.name.trim().equals(famName, ignoreCase = true) }
                when {
                    famName.isBlank() -> nameInput.error = "Enter a family name"
                    famName.length > 60 -> nameInput.error = "Family name must be 60 characters or fewer"
                    exists -> nameInput.error = "That family already exists"
                    ratioRaw.isNotEmpty() && (ratioVal == null || ratioVal <= 0.0 || ratioVal > 1000.0) ->
                        ratioInput.error = "Enter a ratio between 0.01 and 1000"
                    else -> {
                        addBtn.isEnabled = false
                        repository.addFamily(groupId, famName, ratioVal) { result ->
                            if (isFinishing || isDestroyed) return@addFamily
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                                Toast.makeText(this, "$famName added", Toast.LENGTH_SHORT).show()
                            }.onFailure { error ->
                                addBtn.isEnabled = true
                                Log.w("GroupExpenses", "Could not add family", error)
                                Toast.makeText(this, "Couldn't add family.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showEditFamilyDialog(
        family: GroupFamily?,
        currentName: String,
        familyMembers: List<GroupMember>
    ) {
        if (isPersonalGroup || !canDeleteGroup) return
        val nameInput = input(
            "Family name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        ).apply { setText(currentName) }
        val ratioInput = input(
            "Auto (${familyMembers.size.coerceAtLeast(1)})",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        ).apply {
            family?.customRatio?.takeIf { it > 0.0 }?.let {
                setText(MultiFamilyHelper.formatRatioShort(it))
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, margins(bottom = 10))
            addView(
                label("Custom ratio (blank = family strength: ${familyMembers.size.coerceAtLeast(1)})", 12f, muted, false),
                margins(bottom = 4)
            )
            addView(ratioInput, matchWrap())
        }
        val builder = AlertDialog.Builder(this)
            .setTitle("Edit family")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
        if (family != null && familyMembers.isEmpty()) {
            builder.setNeutralButton("Delete") { _, _ ->
                repository.deleteFamily(groupId, family.id) { result ->
                    if (isFinishing || isDestroyed) return@deleteFamily
                    result.onSuccess {
                        loadGroupDetails(false)
                        Toast.makeText(this, "${family.name} deleted", Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(this, "Couldn't delete family.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            val saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveBtn.setOnClickListener {
                val newName = nameInput.text.toString().trim()
                val ratioRaw = ratioInput.text.toString().trim()
                val ratioVal = if (ratioRaw.isEmpty()) null else ratioRaw.toDoubleOrNull()
                val exists = families.any { it.id != family?.id && it.name.trim().equals(newName, ignoreCase = true) }
                when {
                    newName.isBlank() -> nameInput.error = "Enter a family name"
                    newName.length > 60 -> nameInput.error = "Family name must be 60 characters or fewer"
                    exists -> nameInput.error = "That family already exists"
                    ratioRaw.isNotEmpty() && (ratioVal == null || ratioVal <= 0.0 || ratioVal > 1000.0) ->
                        ratioInput.error = "Enter a ratio between 0.01 and 1000"
                    else -> {
                        saveBtn.isEnabled = false
                        if (family != null) {
                            repository.updateFamily(groupId, family, newName, ratioVal, familyMembers) { result ->
                                if (isFinishing || isDestroyed) return@updateFamily
                                result.onSuccess {
                                    dialog.dismiss()
                                    loadGroupDetails(false)
                                    Toast.makeText(this, "Family updated", Toast.LENGTH_SHORT).show()
                                }.onFailure { error ->
                                    saveBtn.isEnabled = true
                                    Log.w("GroupExpenses", "Could not update family", error)
                                    Toast.makeText(this, "Couldn't update family.", Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            repository.createFamilyAndAssignMembers(groupId, newName, ratioVal, familyMembers) { result ->
                                if (isFinishing || isDestroyed) return@createFamilyAndAssignMembers
                                result.onSuccess {
                                    dialog.dismiss()
                                    loadGroupDetails(false)
                                    Toast.makeText(this, "Family updated", Toast.LENGTH_SHORT).show()
                                }.onFailure { error ->
                                    saveBtn.isEnabled = true
                                    Log.w("GroupExpenses", "Could not create/assign family", error)
                                    Toast.makeText(this, "Couldn't update family.", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showAddMemberDialog(
        preselectedFamilyId: String? = null,
        preselectedFamilyName: String? = null
    ) {
        if (isPersonalGroup) return
        val nameInput = input(
            "Name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val phoneInput = input(
            "Phone number (optional)",
            InputType.TYPE_CLASS_PHONE
        )
        val emailInput = input(
            "Email address (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true
        val includeCheck = CheckBox(this).apply {
            text = "Include in within-family calculations"
            textSize = 13.5f
            setTextColor(ink)
            buttonTintList = android.content.res.ColorStateList.valueOf(green)
            isChecked = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            if (!preselectedFamilyName.isNullOrBlank()) {
                addView(label("Family: $preselectedFamilyName (1:1 inside)", 12f, green, true), margins(bottom = 8))
            }
            addView(nameInput, margins(bottom = 8))
            addView(phoneInput, margins(bottom = 8))
            addView(emailInput, if (isMultiFamilyGroup) margins(bottom = 8) else matchWrap())
            if (isMultiFamilyGroup) {
                addView(includeCheck, matchWrap())
                addView(
                    label("Uncheck for kids or dependents who shouldn't owe a share inside the family.", 11.5f, muted, false).apply {
                        setPadding(dp(32), 0, 0, 0)
                    },
                    matchWrap()
                )
            }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (!preselectedFamilyName.isNullOrBlank()) "Add member" else "Add person")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add", null)
            .create()
        dialog.setOnShowListener {
            val addButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            addButton.setOnClickListener {
                val name = nameInput.text.toString().trim()
                val phone = phoneInput.text.toString().trim()
                val email = emailInput.text.toString().trim()
                val normalizedEmail = email.lowercase(Locale.ROOT)

                val nameExists = members.any { it.name.trim().equals(name, ignoreCase = true) }
                val phoneExists = phone.isNotBlank() && members.any { it.phone?.trim() == phone }
                val existingMemberByEmail = if (email.isNotBlank()) {
                    members.firstOrNull {
                        it.email?.trim()?.equals(email, ignoreCase = true) == true
                    }
                } else {
                    null
                }
                val currentUser = FirebaseAuth.getInstance().currentUser
                val isOwnEmail = email.isNotBlank() &&
                    currentUser?.email?.trim()?.equals(email, ignoreCase = true) == true &&
                    currentGroup?.ownerUid == currentUser.uid
                val emailOnGroup = email.isNotBlank() && currentGroup?.memberEmails
                    ?.any { it.trim().equals(normalizedEmail, ignoreCase = true) == true } == true

                when {
                    name.isBlank() ->
                        nameInput.error = "Enter a name"
                    name.length > 80 ->
                        nameInput.error = "Name must be 80 characters or fewer"
                    nameExists ->
                        nameInput.error = "That name is already in this group"
                    phone.length > 24 ->
                        phoneInput.error = "Phone number must be 24 characters or fewer"
                    phoneExists ->
                        phoneInput.error = "This phone number is already in the group"
                    email.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                        emailInput.error = "Enter a valid email address"
                    existingMemberByEmail != null || isOwnEmail || emailOnGroup ->
                        emailInput.error = "This user is already in the group"
                    else -> {
                        addButton.isEnabled = false
                        repository.addMember(
                            groupId = groupId,
                            fullName = name,
                            email = email.ifBlank { null },
                            phone = phone.ifBlank { null },
                            familyId = preselectedFamilyId,
                            family = preselectedFamilyName,
                            splitRatio = 1.0,
                            includeInFamilySplit = if (isMultiFamilyGroup) includeCheck.isChecked else true
                        ) { result ->
                            if (isFinishing || isDestroyed) return@addMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                                if (email.isNotBlank()) {
                                    sendInviteEmailAfterAdd(email, name)
                                } else {
                                    Toast.makeText(this, "$name added", Toast.LENGTH_SHORT).show()
                                }
                            }.onFailure { error ->
                                addButton.isEnabled = true
                                Log.w("GroupExpenses", "Could not add member to group", error)
                                if (error is FirestoreExpenseRepository.DuplicateMemberException) {
                                    val msg = error.message.orEmpty()
                                    when {
                                        msg.contains("phone", ignoreCase = true) -> phoneInput.error = msg
                                        msg.contains("email", ignoreCase = true) -> emailInput.error = msg
                                        else -> nameInput.error = msg
                                    }
                                    loadGroupDetails(false)
                                } else {
                                    Toast.makeText(
                                        this,
                                        error.localizedMessage ?: "Couldn't add this person to the group.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showEditMemberDialog(member: GroupMember) {
        if (isPersonalGroup || !canDeleteGroup) return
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
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true
        val includeCheck = CheckBox(this).apply {
            text = "Include in within-family calculations"
            textSize = 13.5f
            setTextColor(ink)
            buttonTintList = android.content.res.ColorStateList.valueOf(green)
            isChecked = member.includeInFamilySplit
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            if (isMultiFamilyGroup && !member.family.isNullOrBlank()) {
                addView(label("Family: ${member.family} (1:1 inside)", 12f, green, true), margins(bottom = 8))
            }
            addView(nameInput, margins(bottom = if (isSelf && !isMultiFamilyGroup) 0 else 8))
            if (!isSelf) {
                addView(phoneInput, margins(bottom = 8))
                addView(emailInput, if (isMultiFamilyGroup) margins(bottom = 8) else matchWrap())
            }
            if (isMultiFamilyGroup) {
                addView(includeCheck, matchWrap())
                addView(
                    label("Uncheck for kids or dependents who shouldn't owe a share inside the family.", 11.5f, muted, false).apply {
                        setPadding(dp(32), 0, 0, 0)
                    },
                    matchWrap()
                )
            }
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
                val nameExists = members.any { it.id != member.id && it.name.trim().equals(newName, ignoreCase = true) }
                val phoneExists = !isSelf && newPhone.isNotBlank() && members.any { it.id != member.id && it.phone?.trim() == newPhone }
                val emailExists = !isSelf && newEmail.isNotBlank() && members.any {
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
                            newIncludeInFamilySplit = if (isMultiFamilyGroup) includeCheck.isChecked else member.includeInFamilySplit
                        ) { result ->
                            if (isFinishing || isDestroyed) return@updateMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                                if (emailChanged) {
                                    sendInviteEmailAfterAdd(newEmail, newName)
                                } else {
                                    Toast.makeText(
                                        this,
                                        "Person updated",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("GroupExpenses", "Could not update member", error)
                                Toast.makeText(this, "Couldn't update this person.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun sendInviteEmailAfterAdd(email: String, nickname: String) {
        if (!InviteEmailClient.isConfigured(this)) {
            showSendInviteDialog(email, nickname)
            return
        }
        Toast.makeText(this, "$nickname added. Sending invite email…", Toast.LENGTH_SHORT).show()
        InviteEmailClient.sendInvite(
            context = this,
            to = email,
            nickname = nickname,
            groupName = groupName
        ) { sendResult ->
            if (isFinishing || isDestroyed) return@sendInvite
            sendResult.onSuccess {
                Toast.makeText(this, "Invite email sent to $email", Toast.LENGTH_LONG).show()
            }.onFailure { error ->
                Log.w("GroupExpenses", "Apps Script invite email failed", error)
                showSendInviteDialog(
                    email,
                    nickname,
                    fallbackReason = error.localizedMessage ?: "Automatic email couldn't be sent."
                )
            }
        }
    }

    private fun showSendInviteDialog(
        email: String,
        nickname: String,
        fallbackReason: String? = null
    ) {
        if (isFinishing || isDestroyed) return
        val message = buildString {
            if (!fallbackReason.isNullOrBlank()) {
                append(fallbackReason)
                append("\n\n")
            }
            append("$nickname will see $groupName automatically once they sign in with $email. Send them an invite?")
        }
        AlertDialog.Builder(this)
            .setTitle("$nickname added")
            .setMessage(message)
            .setNegativeButton("Done", null)
            .setNeutralButton("Share") { _, _ -> shareInviteText(email, nickname) }
            .setPositiveButton("Send email") { _, _ -> openInviteEmailComposer(email, nickname) }
            .show()
    }

    private fun inviteSubject(): String = "You're invited to join $groupName"

    private fun inviteBody(nickname: String): String {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val inviterEmail = currentUser?.email?.takeIf { it.isNotBlank() } ?: "a group member"
        val inviterName = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: inviterEmail
        return "Hello $nickname,\n\n$inviterName ($inviterEmail) invited you to join the $groupName expense group in Expense Tracker.\n\nSign in to Expense Tracker with this email address to get started."
    }

    private fun openInviteEmailComposer(email: String, nickname: String) {
        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, inviteSubject())
            putExtra(Intent.EXTRA_TEXT, inviteBody(nickname))
        }
        try {
            startActivity(Intent.createChooser(emailIntent, "Send invite email"))
        } catch (_: ActivityNotFoundException) {
            shareInviteText(email, nickname)
        }
    }

    private fun shareInviteText(email: String, nickname: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, inviteSubject())
            putExtra(Intent.EXTRA_TEXT, inviteBody(nickname))
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Share invite"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "No email or sharing app found on this device.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openAddExpenseScreen() {
        startActivity(
            Intent(this, AddExpenseActivity::class.java)
                .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
                .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
        )
    }

    private fun promptExcelExport() {
        val scoped = ExpenseDateFilter.filterExpenses(allExpenses, activeFilter)
        val displayCount = ExpenseRowUi.groupExpensesForDisplay(scoped).size
        if (displayCount == 0) {
            Toast.makeText(this, "No expenses to download for ${activeFilter.displayLabel()}.", Toast.LENGTH_SHORT).show()
            return
        }
        val txLabel = if (displayCount == 1) "1 expense" else "$displayCount expenses"
        AlertDialog.Builder(this)
            .setTitle("Download Excel report?")
            .setMessage("Do you want to download $txLabel from $groupName (${activeFilter.displayLabel()}) as a formatted Excel (.xlsx) file?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Download") { _, _ -> startExcelExport() }
            .show()
    }

    private fun startExcelExport(
        expensesToExport: List<Expense> = ExpenseDateFilter.filterExpenses(allExpenses, activeFilter),
        deleteAfterSuccess: Boolean = false
    ) {
        val snapshotGroup = currentGroup
        val snapshotGroupName = groupName
        val snapshotExpenses = expensesToExport.toList()
        val snapshotMembers = members.map { member ->
            val paid = snapshotExpenses.sumOf { exp ->
                exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
            }
            member.copy(contribution = paid)
        }
        val snapshotNames = memberNames.toMap()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            pendingExportFileName = ExpenseExcelExporter.suggestedFileName(snapshotGroupName)
            pendingExportExpenses = snapshotExpenses
            pendingDeleteAfterExport = deleteAfterSuccess
            createExcelLauncher.launch(pendingExportFileName)
            return
        }

        Toast.makeText(this, "Preparing Excel report…", Toast.LENGTH_SHORT).show()
        val snapshotFamilies = families.toList()
        exportExecutor.execute {
            val result = runCatching {
                ExpenseExcelExporter.saveToDownloads(
                    context = applicationContext,
                    group = snapshotGroup,
                    groupName = snapshotGroupName,
                    members = snapshotMembers,
                    expenses = snapshotExpenses,
                    memberNames = snapshotNames,
                    families = snapshotFamilies
                )
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { exported ->
                    if (deleteAfterSuccess) {
                        performDeleteGroup(savedFileName = exported.fileName)
                    } else {
                        showExcelSavedDialog(exported.uri, exported.fileName)
                    }
                }.onFailure { error ->
                    Log.w("GroupExpenses", "Excel export failed", error)
                    val msg = if (deleteAfterSuccess) {
                        "Couldn't save Excel backup. Group was not deleted."
                    } else {
                        error.localizedMessage ?: "Couldn't create Excel file."
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun writeExcelToUri(
        uri: Uri,
        fileName: String,
        expensesSnapshot: List<Expense>?,
        deleteAfterSuccess: Boolean
    ) {
        val snapshotGroup = currentGroup
        val snapshotGroupName = groupName
        val snapshotExpenses = (expensesSnapshot ?: allExpenses).toList()
        val snapshotMembers = members.map { member ->
            val paid = snapshotExpenses.sumOf { exp ->
                exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
            }
            member.copy(contribution = paid)
        }
        val snapshotNames = memberNames.toMap()
        val snapshotFamilies = families.toList()

        exportExecutor.execute {
            val result = runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    ExpenseExcelExporter.writeToOutputStream(
                        out = out,
                        group = snapshotGroup,
                        groupName = snapshotGroupName,
                        members = snapshotMembers,
                        expenses = snapshotExpenses,
                        memberNames = snapshotNames,
                        families = snapshotFamilies
                    )
                } ?: throw IllegalStateException("Couldn't open selected file.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    if (deleteAfterSuccess) {
                        performDeleteGroup(savedFileName = fileName)
                    } else {
                        showExcelSavedDialog(uri, fileName)
                    }
                }.onFailure { error ->
                    Log.w("GroupExpenses", "Excel export failed", error)
                    val msg = if (deleteAfterSuccess) {
                        "Couldn't save Excel backup. Group was not deleted."
                    } else {
                        error.localizedMessage ?: "Couldn't save Excel file."
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showExcelSavedDialog(uri: Uri, fileName: String) {
        val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        AlertDialog.Builder(this)
            .setTitle("Excel report saved")
            .setMessage("Saved to Downloads:\n$fileName")
            .setNegativeButton("Done", null)
            .setNeutralButton("Share") { _, _ ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(Intent.createChooser(shareIntent, "Share Excel report"))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, "No app available to share this file.", Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("Open") { _, _ ->
                val openIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(openIntent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        this,
                        "No spreadsheet app installed. Find the file in Downloads.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .show()
    }

    override fun onDestroy() {
        exportExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun renderDetails(loadedMembers: List<GroupMember>, expenses: List<Expense>) {
        allExpenses = expenses
        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(expenses, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
        }
        val scopedExpenses = ExpenseDateFilter.filterExpenses(expenses, activeFilter)
        val nonSettlementExpenses = scopedExpenses.filter { !it.isSettlement }
        summaryText.text = "₹${formatAmount(nonSettlementExpenses.sumOf { it.amount })}"
        summaryPeriod.text = activeFilter.displayLabel()
        filterBar.render(activeFilter, expenses)

        renderMembers(loadedMembers, scopedExpenses)
        categoryBreakdown.removeAllViews()
        val totals = nonSettlementExpenses.groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.amount } }
            .toList()
            .sortedByDescending { it.second }
        if (totals.isEmpty()) {
            categoryBreakdown.addView(label("No spending recorded yet", 13f, muted, false))
        } else {
            val max = totals.maxOf { it.second }.coerceAtLeast(1.0)
            totals.forEachIndexed { index, (category, amount) ->
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(label(category, 13f, ink, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                top.addView(label("₹${formatAmount(amount)}", 13f, ink, true))
                item.addView(top)
                val track = View(this).apply {
                    background = rounded(Color.rgb(236, 241, 237), 5)
                }
                val progress = View(this).apply {
                    background = rounded(if (index == 0) green else Color.rgb(129, 165, 142), 5)
                }
                val bar = android.widget.FrameLayout(this).apply {
                    addView(track, android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(6)
                    ))
                    addView(progress, android.widget.FrameLayout.LayoutParams(
                        (resources.displayMetrics.widthPixels * 0.72 * (amount / max)).toInt().coerceAtLeast(dp(8)),
                        dp(6)
                    ))
                }
                item.addView(bar, margins(top = 7))
                categoryBreakdown.addView(item, margins(bottom = if (index == totals.lastIndex) 0 else 12))
            }
        }

        expenseList.removeAllViews()
        if (scopedExpenses.isEmpty()) {
            val empty = card().apply {
                gravity = Gravity.CENTER
                addView(label("Nothing here yet", 16f, ink, true))
                addView(label(
                    if (activeFilter.mode == ExpenseDateFilter.Mode.ALL_TIME) "Your saved expenses will appear here."
                    else "No expenses recorded for ${activeFilter.displayLabel()}.",
                    13f, muted, false
                ).apply {
                    setPadding(0, dp(5), 0, 0)
                })
            }
            expenseList.addView(empty)
        } else {
            val displayItems = ExpenseRowUi.groupExpensesForDisplay(scopedExpenses)
            val familyTagsMap = ExpenseRowUi.buildFamilyNameByTargetId(currentGroup, loadedMembers, families)
            val recentItems = displayItems.take(3)
            recentItems.forEach { item ->
                val row = ExpenseRowUi.buildTransactionRow(
                    activity = this,
                    items = item,
                    memberNames = memberNames,
                    showMemberTags = !isPersonalGroup &&
                        (loadedMembers.size > 1 || (currentGroup?.isMultiFamily == true && families.size > 1)),
                    auditSummary = ExpenseRowUi.buildAuditSummaryLine(currentGroup, loadedMembers, item),
                    targetFamilyNames = familyTagsMap
                ) {
                    ExpenseRowUi.showItemOptions(
                        activity = this,
                        repository = repository,
                        group = currentGroup,
                        groupId = groupId,
                        items = item,
                        memberNames = memberNames,
                        members = loadedMembers,
                        onChanged = { loadGroupDetails(false) }
                    )
                }
                expenseList.addView(row, margins(bottom = 9))
            }
            if (displayItems.size > 3) {
                val seeMoreButton = Button(this).apply {
                    text = "See more (${displayItems.size} total)"
                    isAllCaps = false
                    textSize = 14f
                    setTextColor(green)
                    typeface = Typeface.DEFAULT_BOLD
                    background = rounded(Color.WHITE, 14, line)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setOnClickListener {
                        startActivity(
                            Intent(this@GroupExpensesActivity, AllExpensesActivity::class.java)
                                .putExtra(AllExpensesActivity.EXTRA_GROUP_ID, groupId)
                                .putExtra(AllExpensesActivity.EXTRA_GROUP_NAME, groupName)
                                .let { activeFilter.putIntoIntent(it) }
                        )
                    }
                }
                expenseList.addView(seeMoreButton, margins(top = 2))
            }
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(Color.WHITE, 20, line)
    }

    private fun input(hintText: String, inputTypeValue: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeValue
        isSingleLine = true
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = rounded(Color.rgb(247, 249, 247), 14, line)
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

    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
