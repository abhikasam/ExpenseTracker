package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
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
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val expenseCategories = listOf("Food", "Transport", "Shopping", "Bills", "Health", "Entertainment", "Other")

class GroupExpensesActivity : AppCompatActivity() {
    private var groupId: Long = -1L
    private lateinit var groupName: String
    private var isPersonalGroup = false

    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
    }
    private lateinit var database: ExpenseDatabase
    private lateinit var amountInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var categoryInput: Spinner
    private lateinit var payerInput: Spinner
    private lateinit var membersContainer: LinearLayout
    private var members: List<GroupMember> = emptyList()
    private var memberNames: Map<Long, String> = emptyMap()
    private lateinit var summaryText: TextView
    private lateinit var summaryPeriod: TextView
    private lateinit var categoryBreakdown: LinearLayout
    private lateinit var expenseList: LinearLayout

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        database = ExpenseDatabase(this)
        groupId = intent.getLongExtra(EXTRA_GROUP_ID, -1L)
        val selectedGroup = database.getGroup(groupId)
        if (selectedGroup == null) {
            finish()
            return
        }
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        if (selectedGroup.isPersonal && selectedGroup.ownerUid != currentUid) {
            finish()
            return
        }
        groupName = selectedGroup.name
        isPersonalGroup = selectedGroup.isPersonal
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        createScreen()
        refreshMembers()
        refreshExpenses()
    }

    override fun onResume() {
        super.onResume()
        requireVerifiedSession()
    }

    private fun requireVerifiedSession(): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.isEmailVerified == true) return true
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun createScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(30))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label(if (isPersonalGroup) "PERSONAL GROUP" else "GROUP EXPENSES", 12f, muted, true))
        brand.addView(label(groupName, 27f, ink, true).apply {
            setPadding(0, dp(3), 0, 0)
        })
        topRow.addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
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
            visibility = if (isPersonalGroup) View.GONE else View.VISIBLE
            setOnClickListener { showAddMemberDialog() }
        })
        peopleCard.addView(peopleHeading)
        peopleCard.addView(label(
            if (isPersonalGroup) "Only you can add expenses to this personal group."
            else "D marks a removed person; their paid total and expenses remain.",
            12f,
            muted,
            false
        ).apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        peopleCard.addView(membersContainer)
        content.addView(peopleCard, margins(bottom = 14))

        val breakdownCard = card()
        val breakdownHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        breakdownHeading.addView(label("Spending by category", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        breakdownHeading.addView(label("This month", 12f, muted, false))
        breakdownCard.addView(breakdownHeading)
        categoryBreakdown = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        breakdownCard.addView(categoryBreakdown)
        content.addView(breakdownCard, margins(bottom = 22))

        val formCard = card()
        formCard.addView(label("Add an expense", 19f, ink, true))
        formCard.addView(label("Keep track of the little things.", 13f, muted, false).apply {
            setPadding(0, dp(3), 0, dp(16))
        })

        amountInput = input("Amount", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        formCard.addView(amountInput, margins(bottom = 10))
        categoryInput = Spinner(this).apply {
            adapter = ArrayAdapter(this@GroupExpensesActivity, android.R.layout.simple_spinner_dropdown_item, expenseCategories)
            background = rounded(Color.rgb(247, 249, 247), 14, line)
            setPadding(dp(13), dp(3), dp(13), dp(3))
        }
        formCard.addView(categoryInput, margins(bottom = 10))
        payerInput = Spinner(this).apply {
            background = rounded(Color.rgb(247, 249, 247), 14, line)
            setPadding(dp(13), dp(3), dp(13), dp(3))
        }
        formCard.addView(payerInput, margins(bottom = 10))
        noteInput = input("Note (optional)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        formCard.addView(noteInput, margins(bottom = 14))
        formCard.addView(Button(this).apply {
            text = "Add expense"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 14)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { addExpense() }
        }, matchWrap())
        content.addView(formCard, margins(bottom = 24))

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

    private fun refreshMembers() {
        members = database.getMembers(groupId)
        memberNames = database.getMemberNames(groupId)
        val activeMembers = members.filter { it.isActive }
        membersContainer.removeAllViews()
        if (members.isEmpty()) {
            membersContainer.addView(label("Add people to track who paid.", 13f, muted, false))
        } else {
            members.forEachIndexed { index, member ->
                val removed = !member.isActive
                val red = Color.rgb(183, 55, 62)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), if (index == 0) 0 else dp(8), dp(8), dp(8))
                    if (removed) background = rounded(Color.rgb(255, 241, 241), 13)
                }
                val badge = TextView(this).apply {
                    text = if (removed) "D" else member.name.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(if (removed) red else green)
                    background = rounded(if (removed) Color.rgb(255, 220, 222) else Color.rgb(231, 240, 234), 12)
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))
                row.addView(label(member.name, 14f, if (removed) red else ink, true).apply {
                    setPadding(dp(10), 0, dp(8), 0)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (removed) {
                    row.addView(TextView(this).apply {
                        text = "Add back"
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(green)
                        gravity = Gravity.CENTER
                        setPadding(dp(10), dp(7), dp(10), dp(7))
                        background = rounded(Color.rgb(231, 240, 234), 10)
                        contentDescription = "Add back ${member.name}"
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            if (database.restoreMember(groupId, member.id)) {
                                refreshExpenses()
                            }
                        }
                    })
                }
                row.addView(label("₹${formatAmount(member.contribution)}", 14f, if (removed) red else ink, true))
                if (member.isActive || member.contribution == 0.0) {
                    row.isClickable = true
                    row.isFocusable = true
                    row.setOnClickListener { showMemberOptions(member) }
                }
                membersContainer.addView(row, margins(bottom = 5))
            }
        }

        if (::payerInput.isInitialized) {
            payerInput.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                activeMembers.map { it.name }
            )
        }
    }

    private fun showMemberOptions(member: GroupMember) {
        if (isPersonalGroup) return
        val canDeletePermanently = member.contribution == 0.0
        val actions = if (canDeletePermanently) {
            if (member.isActive) arrayOf("Edit name", "Delete completely")
            else arrayOf("Delete completely")
        } else {
            arrayOf("Edit name", "Remove person")
        }
        AlertDialog.Builder(this)
            .setTitle(member.name)
            .setItems(actions) { _, choice ->
                when {
                    canDeletePermanently && !member.isActive -> confirmPermanentDeleteMember(member)
                    choice == 0 -> showEditMemberDialog(member)
                    canDeletePermanently -> confirmPermanentDeleteMember(member)
                    else -> confirmDeleteMember(member)
                }
            }
            .show()
    }

    private fun showEditMemberDialog(member: GroupMember) {
        val nameInput = input("Person's name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
            .apply { setText(member.name) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit person's name")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = nameInput.text.toString().trim()
                if (newName.isBlank()) {
                    nameInput.error = "Enter a name"
                } else if (!database.renameMember(groupId, member.id, newName)) {
                    nameInput.error = "That name is already in this group"
                } else {
                    refreshExpenses()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun confirmPermanentDeleteMember(member: GroupMember) {
        if (member.isActive && members.count { it.isActive } <= 1) {
            AlertDialog.Builder(this)
                .setMessage("Keep at least one active person in the group.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setMessage("Delete ${member.name} completely? They have no recorded contribution, so their member entry can be removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete completely") { _, _ ->
                if (database.deleteMemberPermanently(groupId, member.id)) {
                    refreshExpenses()
                } else {
                    Toast.makeText(
                        this,
                        "This person has an expense or is the last active group member, so they were kept in the group.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .show()
    }

    private fun confirmDeleteMember(member: GroupMember) {
        if (members.count { it.isActive } <= 1) {
            AlertDialog.Builder(this)
                .setMessage("Keep at least one person in the group so expenses can be assigned.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setMessage(
                "Remove ${member.name}? Their past expenses will stay attributed to them."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (database.deleteMember(groupId, member.id)) {
                    refreshExpenses()
                }
            }
            .show()
    }

    private fun showAddMemberDialog() {
        if (isPersonalGroup) return
        val firstNameInput = input(
            "First name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val lastNameInput = input(
            "Last name",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val emailInput = input(
            "Email address",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(firstNameInput, margins(bottom = 8))
            addView(lastNameInput, margins(bottom = 8))
            addView(emailInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Invite by email")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add & invite", null)
            .create()
        dialog.setOnShowListener {
            val inviteButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            inviteButton.setOnClickListener {
                val firstName = firstNameInput.text.toString().trim()
                val lastName = lastNameInput.text.toString().trim()
                val email = emailInput.text.toString().trim()
                when {
                    firstName.isBlank() -> firstNameInput.error = "Enter the person's first name"
                    lastName.isBlank() -> lastNameInput.error = "Enter the person's last name"
                    !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                        emailInput.error = "Enter a valid email address"
                    database.hasMemberEmail(groupId, email) ->
                        emailInput.error = "This email is already in the group"
                    else -> {
                        inviteButton.isEnabled = false
                        val inviteData = mapOf(
                            "to" to email,
                            "firstName" to firstName,
                            "lastName" to lastName,
                            "groupName" to groupName
                        )
                        FirebaseFunctions.getInstance().apply {
                            if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                                useEmulator("10.0.2.2", 5001)
                            }
                        }.getHttpsCallable("sendGroupInvitation")
                            .call(inviteData)
                            .addOnSuccessListener {
                                val fullName = "$firstName $lastName"
                                if (database.addMember(groupId, email, fullName)) {
                                    refreshMembers()
                                    dialog.dismiss()
                                    Toast.makeText(
                                        this,
                                        "Invitation sent to $fullName",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    inviteButton.isEnabled = true
                                    Toast.makeText(
                                        this,
                                        "Invitation was sent, but this person couldn't be added to the group.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                            .addOnFailureListener { error ->
                                inviteButton.isEnabled = true
                                Log.w("GroupExpenses", "Group invitation send failed", error)
                                val message = when ((error as? FirebaseFunctionsException)?.code) {
                                    FirebaseFunctionsException.Code.NOT_FOUND ->
                                        "The invitation service isn't deployed to Firebase yet."
                                    FirebaseFunctionsException.Code.UNAUTHENTICATED,
                                    FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                                        "Verify your email address before sending invitations."
                                    FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                                        "Email delivery isn't configured. Check the SMTP settings and sender address."
                                    FirebaseFunctionsException.Code.UNAVAILABLE,
                                    FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                                        "The email service is unavailable. Check the SMTP host, port, and credentials."
                                    FirebaseFunctionsException.Code.INVALID_ARGUMENT ->
                                        error.message ?: "Check the invite details and try again."
                                    else ->
                                        "Couldn't send the invitation. Check Firebase Function deployment and SMTP settings."
                                }
                                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                            }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun addExpense() {

        val amount = amountInput.text.toString().trim().toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            amountInput.error = "Enter an amount greater than zero"
            return
        }
        val payer = members.filter { it.isActive }.getOrNull(payerInput.selectedItemPosition) ?: return
        database.insert(
            groupId,
            payer.id,
            amount,
            categoryInput.selectedItem.toString(),
            noteInput.text.toString().trim(),
            today()
        )
        amountInput.text.clear()
        noteInput.text.clear()
        categoryInput.setSelection(0)
        refreshExpenses()
    }

    private fun refreshExpenses() {
        val expenses = database.getAll(groupId)
        val month = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        val monthExpenses = expenses.filter { it.date.startsWith(month) }
        summaryText.text = "₹${formatAmount(monthExpenses.sumOf { it.amount })}"
        summaryPeriod.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())

        refreshMembers()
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
            expenses.forEach { expense ->
                expenseList.addView(expenseRow(expense), margins(bottom = 9))
            }
        }
    }

    private fun expenseRow(expense: Expense): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(13), dp(15), dp(13))
            background = rounded(Color.WHITE, 18, line)
            isClickable = true
            isFocusable = true
        }
        val badgeColor = categoryColor(expense.category)
        row.addView(TextView(this).apply {
            text = categoryMark(expense.category)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(badgeColor)
            background = rounded(tint(badgeColor), 13)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        details.addView(label(expense.category, 15f, ink, true))
        val payerName = memberNames[expense.paidByMemberId] ?: "Unknown"
        val subtitle = listOf("Paid by $payerName", expense.note.ifBlank { null }, displayDate(expense.date))
            .filterNotNull().joinToString(" · ")
        details.addView(label(subtitle, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }.also { it.setPadding(0, dp(3), 0, 0) })
        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(label("₹${formatAmount(expense.amount)}", 15f, ink, true))
        row.setOnClickListener { showExpenseOptions(expense) }
        return row
    }

    private fun showExpenseOptions(expense: Expense) {
        AlertDialog.Builder(this).setTitle(expense.category)
            .setItems(arrayOf("Edit", "Delete")) { _, choice ->
                if (choice == 0) showEditDialog(expense) else confirmDelete(expense)
            }.show()
    }

    private fun showEditDialog(expense: Expense) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val amount = input("Amount (₹)", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            .apply { setText(expense.amount.toString()) }
        val category = Spinner(this).apply {
            adapter = ArrayAdapter(this@GroupExpensesActivity, android.R.layout.simple_spinner_dropdown_item, expenseCategories)
            setSelection(expenseCategories.indexOf(expense.category).coerceAtLeast(0))
        }
        val activeMembers = members.filter { it.isActive }
        val payer = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@GroupExpensesActivity,
                android.R.layout.simple_spinner_dropdown_item,
                activeMembers.map { it.name }
            )
            setSelection(activeMembers.indexOfFirst { it.id == expense.paidByMemberId }.coerceAtLeast(0))
        }
        val note = input("Note (optional)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
            .apply { setText(expense.note) }
        container.addView(amount, margins(bottom = 8))
        container.addView(category, margins(bottom = 8))
        container.addView(payer, margins(bottom = 8))
        container.addView(note)
        val dialog = AlertDialog.Builder(this).setTitle("Edit expense").setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updatedAmount = amount.text.toString().trim().toDoubleOrNull()
                if (updatedAmount == null || updatedAmount <= 0.0) {
                    amount.error = "Enter an amount greater than zero"
                } else {
                    val selectedPayer = activeMembers.getOrNull(payer.selectedItemPosition)
                    if (selectedPayer == null) {
                        amount.error = "Add a person to this group first"
                        return@setOnClickListener
                    }
                    database.update(expense.copy(
                        paidByMemberId = selectedPayer.id,
                        amount = updatedAmount,
                        category = category.selectedItem.toString(),
                        note = note.text.toString().trim()
                    ))
                    refreshExpenses()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun confirmDelete(expense: Expense) {
        AlertDialog.Builder(this).setMessage("Delete this expense?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                database.delete(groupId, expense.id)
                refreshExpenses()
            }
            .show()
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

    private fun categoryColor(category: String): Int = when (category) {
        "Food" -> Color.rgb(204, 126, 73)
        "Transport" -> Color.rgb(73, 128, 164)
        "Shopping" -> Color.rgb(144, 105, 164)
        "Bills" -> Color.rgb(195, 155, 66)
        "Health" -> Color.rgb(75, 145, 116)
        "Entertainment" -> Color.rgb(186, 105, 119)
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
        else -> "•"
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    private fun displayDate(value: String): String = try {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(value)
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date ?: Date())
    } catch (_: Exception) {
        value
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
