package com.example.expensetracker

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GroupExpensesActivity : AppCompatActivity() {
    private var groupId: String = ""
    private var currentGroup: ExpenseGroup? = null
    private lateinit var groupName: String
    private var isPersonalGroup = false
    private var canDeleteGroup = false

    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
    }
    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var membersContainer: LinearLayout
    private var members: List<GroupMember> = emptyList()
    private var memberNames: Map<String, String> = emptyMap()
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

    private fun confirmDeleteGroup() {
        if (!canDeleteGroup) return
        AlertDialog.Builder(this)
            .setTitle("Delete group?")
            .setMessage("Delete $groupName and all of its members and expenses? This can't be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                repository.deleteGroup(groupId) { result ->
                    if (isFinishing || isDestroyed) return@deleteGroup
                    result.onSuccess {
                        Toast.makeText(this, "Group deleted", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        Log.w("GroupExpenses", "Could not delete group", error)
                        Toast.makeText(this, "Couldn't delete this group", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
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
        topRow.addView(label(groupName, 22f, ink, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        ).apply {
            marginStart = dp(14)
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
        hero.addView(label("Your expenses this month", 14f, Color.rgb(210, 228, 215), false))
        content.addView(hero, margins(bottom = 14))

        val peopleCard = card()
        val peopleHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        peopleHeading.addView(label("People", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        peopleHeading.addView(TextView(this).apply {
            text = "+ Add person"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(green)
            setPadding(dp(8), dp(5), dp(4), dp(5))
            visibility = if (canDeleteGroup) View.VISIBLE else View.GONE
            setOnClickListener { showAddMemberDialog() }
        })
        peopleCard.addView(peopleHeading)
        peopleCard.addView(label(
            if (isPersonalGroup) "Only you can add expenses to this personal group."
            else "Edit icon marks a person without an email.",
            12f,
            muted,
            false
        ).apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        peopleCard.addView(membersContainer)
        content.addView(peopleCard, margins(bottom = 14))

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
        content.addView(addExpenseButton, margins(bottom = 14))

        val breakdownCard = card().apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Open category pie charts"
            setOnClickListener {
                startActivity(
                    Intent(this@GroupExpensesActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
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

    private data class SplitSettlement(
        val fromMemberId: String,
        val toMemberId: String,
        val amount: Double
    )

    private fun computeSplitBalances(expenses: List<Expense>): Pair<Map<String, Double>, List<SplitSettlement>> {
        val netByMember = mutableMapOf<String, Double>()
        expenses.forEach { expense ->
            if (expense.resolvedType != EXPENSE_TYPE_SPLIT || expense.splitShares.isEmpty()) return@forEach
            expense.resolvedPayers.forEach { payer ->
                netByMember[payer.memberId] = (netByMember[payer.memberId] ?: 0.0) + payer.amount
            }
            expense.splitShares.forEach { share ->
                netByMember[share.memberId] = (netByMember[share.memberId] ?: 0.0) - share.amount
            }
        }
        val debtors = netByMember
            .filter { it.value < -0.009 }
            .map { it.key to -it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val creditors = netByMember
            .filter { it.value > 0.009 }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
            .toMutableList()

        val settlements = mutableListOf<SplitSettlement>()
        var dIdx = 0
        var cIdx = 0
        while (dIdx < debtors.size && cIdx < creditors.size) {
            val (debtorId, debt) = debtors[dIdx]
            val (creditorId, credit) = creditors[cIdx]
            val transfer = minOf(debt, credit)
            if (transfer > 0.009) {
                settlements += SplitSettlement(debtorId, creditorId, transfer)
            }
            val newDebt = debt - transfer
            val newCredit = credit - transfer
            if (newDebt <= 0.009) dIdx++ else debtors[dIdx] = debtorId to newDebt
            if (newCredit <= 0.009) cIdx++ else creditors[cIdx] = creditorId to newCredit
        }
        return netByMember to settlements
    }

    private fun renderMembers(loadedMembers: List<GroupMember>, expenses: List<Expense>) {
        members = loadedMembers
        val memberNamesMap = loadedMembers.associate { member ->
            member.id to displayMemberName(member)
        }
        memberNames = memberNamesMap
        val (splitNetByMember, settlements) = if (isPersonalGroup) {
            emptyMap<String, Double>() to emptyList()
        } else {
            computeSplitBalances(expenses)
        }
        val oweRed = Color.rgb(176, 49, 57)

        membersContainer.removeAllViews()
        if (members.isEmpty()) {
            membersContainer.addView(label("Add people to track who paid.", 13f, muted, false))
        } else {
            val pencilPath = "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9"
            members.forEach { member ->
                val missingEmail = !isPersonalGroup && member.email.isNullOrBlank()
                val shownName = displayMemberName(member)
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
                    setTextColor(green)
                    background = rounded(Color.rgb(231, 240, 234), 12)
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))
                val nameColumn = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, dp(8), 0)
                }
                nameColumn.addView(label(shownName, 14f, ink, true))
                if (missingEmail && !member.phone.isNullOrBlank()) {
                    nameColumn.addView(label(member.phone, 11f, muted, false))
                }
                val net = splitNetByMember[member.id] ?: 0.0
                if (net < -0.009) {
                    nameColumn.addView(label("Owes ₹${formatAmount(-net)}", 11f, oweRed, true))
                } else if (net > 0.009) {
                    nameColumn.addView(label("Gets back ₹${formatAmount(net)}", 11f, green, true))
                }
                row.addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (missingEmail && canDeleteGroup) {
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
                row.addView(label("₹${formatAmount(member.contribution)}", 14f, ink, true))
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
                membersContainer.addView(row, margins(bottom = 5))
            }

            if (settlements.isNotEmpty()) {
                val summaryBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(Color.rgb(244, 247, 244), 12, line)
                }
                summaryBox.addView(label("SPLIT BALANCES", 11f, muted, true), margins(bottom = 6))
                settlements.forEachIndexed { index, settlement ->
                    val fromName = memberNamesMap[settlement.fromMemberId] ?: "Unknown"
                    val toName = memberNamesMap[settlement.toMemberId] ?: "Unknown"
                    val lineRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val verb = if (fromName == "You") "owe" else "owes"
                    lineRow.addView(
                        label("$fromName $verb $toName", 13f, ink, false),
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    lineRow.addView(label("₹${formatAmount(settlement.amount)}", 13f, oweRed, true))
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

    private fun showAddMemberDialog() {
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
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, margins(bottom = 8))
            addView(phoneInput, margins(bottom = 8))
            addView(emailInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Add person")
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
                    ?.any { it.trim().equals(normalizedEmail, ignoreCase = true) } == true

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
                            phone = phone.ifBlank { null }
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
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, margins(bottom = 8))
            addView(phoneInput, margins(bottom = 8))
            addView(emailInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit person")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val newName = nameInput.text.toString().trim()
                val newPhone = phoneInput.text.toString().trim()
                val newEmail = emailInput.text.toString().trim()
                val nameExists = members.any { it.id != member.id && it.name.trim().equals(newName, ignoreCase = true) }
                val phoneExists = newPhone.isNotBlank() && members.any { it.id != member.id && it.phone?.trim() == newPhone }
                val emailExists = newEmail.isNotBlank() && members.any {
                    it.id != member.id && it.email?.trim()?.equals(newEmail, ignoreCase = true) == true
                }
                when {
                    newName.isBlank() -> nameInput.error = "Enter a name"
                    newName.length > 80 -> nameInput.error = "Name must be 80 characters or fewer"
                    nameExists -> nameInput.error = "That name is already in this group"
                    newPhone.length > 24 -> phoneInput.error = "Phone number must be 24 characters or fewer"
                    phoneExists -> phoneInput.error = "This phone number is already in the group"
                    newEmail.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(newEmail).matches() ->
                        emailInput.error = "Enter a valid email address"
                    emailExists -> emailInput.error = "This email is already in the group"
                    else -> {
                        saveButton.isEnabled = false
                        val emailChanged = newEmail.isNotBlank() &&
                            !newEmail.equals(member.email.orEmpty(), ignoreCase = true)
                        repository.updateMember(
                            groupId = groupId,
                            member = member,
                            newName = newName,
                            newEmail = newEmail.ifBlank { null },
                            newPhone = newPhone.ifBlank { null }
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

    private fun renderDetails(loadedMembers: List<GroupMember>, expenses: List<Expense>) {
        val month = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        val monthExpenses = expenses.filter { it.date.startsWith(month) }
        summaryText.text = "₹${formatAmount(monthExpenses.sumOf { it.amount })}"
        summaryPeriod.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())

        renderMembers(loadedMembers, expenses)
        categoryBreakdown.removeAllViews()
        val totals = monthExpenses.groupBy { it.category }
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
        if (expenses.isEmpty()) {
            val empty = card().apply {
                gravity = Gravity.CENTER
                addView(label("Nothing here yet", 16f, ink, true))
                addView(label("Your saved expenses will appear here.", 13f, muted, false).apply {
                    setPadding(0, dp(5), 0, 0)
                })
            }
            expenseList.addView(empty)
        } else {
            val displayItems = ExpenseRowUi.groupExpensesForDisplay(expenses)
            val recentItems = displayItems.take(3)
            recentItems.forEach { item ->
                val row = ExpenseRowUi.buildTransactionRow(
                    activity = this,
                    items = item,
                    memberNames = memberNames
                ) {
                    ExpenseRowUi.showItemOptions(
                        activity = this,
                        repository = repository,
                        group = currentGroup,
                        groupId = groupId,
                        items = item,
                        memberNames = memberNames,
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
