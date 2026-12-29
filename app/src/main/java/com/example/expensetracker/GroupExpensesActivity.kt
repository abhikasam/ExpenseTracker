package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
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
    private var groupId: String = ""
    private var currentGroup: ExpenseGroup? = null
    private lateinit var groupName: String
    private var isPersonalGroup = false
    private var canDeleteGroup = false

    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
    }
    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var amountInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var categoryInput: Spinner
    private lateinit var payerInput: Spinner
    private lateinit var membersContainer: LinearLayout
    private var members: List<GroupMember> = emptyList()
    private var activePayerMembers: List<GroupMember> = emptyList()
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
        formCard.addView(label("Paid by", 12f, muted, true), margins(bottom = 4))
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

    private fun renderMembers(loadedMembers: List<GroupMember>) {
        members = loadedMembers
        memberNames = loadedMembers.associate { member ->
            val labelName = displayMemberName(member)
            member.id to if (member.isActive) labelName else "$labelName (removed)"
        }
        val activeMembers = members.filter { it.isActive }
        activePayerMembers = activeMembers
        membersContainer.removeAllViews()
        if (members.isEmpty()) {
            membersContainer.addView(label("Add people to track who paid.", 13f, muted, false))
        } else {
            members.forEachIndexed { index, member ->
                val removed = !member.isActive
                val shownName = displayMemberName(member)
                val red = Color.rgb(183, 55, 62)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), if (index == 0) 0 else dp(8), dp(8), dp(8))
                    if (removed) background = rounded(Color.rgb(255, 241, 241), 13)
                }
                val badge = TextView(this).apply {
                    text = if (removed) "D" else shownName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(if (removed) red else green)
                    background = rounded(if (removed) Color.rgb(255, 220, 222) else Color.rgb(231, 240, 234), 12)
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)))
                row.addView(label(shownName, 14f, if (removed) red else ink, true).apply {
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
                        contentDescription = "Add back $shownName"
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            repository.setMemberActive(groupId, member, true) { result ->
                                if (isFinishing || isDestroyed) return@setMemberActive
                                result.onSuccess { loadGroupDetails(false) }
                                    .onFailure { Toast.makeText(this@GroupExpensesActivity, "Couldn't restore member.", Toast.LENGTH_LONG).show() }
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
                activePayerMembers.map { displayMemberName(it) }
            )
            val currentUserPayerIndex = activePayerMembers.indexOfFirst {
                isCurrentUser(it)
            }
            payerInput.setSelection(currentUserPayerIndex.coerceAtLeast(0))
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

    private fun paidByUidFor(payer: GroupMember): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return payer.userUid ?: user.uid.takeIf { isCurrentUser(payer) }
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
            .setTitle(displayMemberName(member))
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
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val newName = nameInput.text.toString().trim()
                val duplicate = members.any { it.id != member.id && it.name.equals(newName, ignoreCase = true) }
                when {
                    newName.isBlank() -> nameInput.error = "Enter a name"
                    duplicate -> nameInput.error = "That name is already in this group"
                    else -> {
                        saveButton.isEnabled = false
                        repository.renameMember(groupId, member.id, newName) { result ->
                            if (isFinishing || isDestroyed) return@renameMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("GroupExpenses", "Rename member failed", error)
                                nameInput.error = "Couldn't rename this person."
                            }
                        }
                    }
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
        if (member.id == currentGroup?.ownerUid || member.id == "owner" || member.contribution != 0.0) {
            Toast.makeText(
                this,
                "This person can't be deleted completely from this group.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        AlertDialog.Builder(this)
            .setMessage("Delete ${member.name} completely? They have no recorded contribution, so their member entry can be removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete completely") { _, _ ->
                repository.deleteMemberPermanently(groupId, member) { result ->
                    if (isFinishing || isDestroyed) return@deleteMemberPermanently
                    result.onSuccess { loadGroupDetails(false) }
                        .onFailure { error ->
                            Log.w("GroupExpenses", "Delete member failed", error)
                            Toast.makeText(this, "Couldn't delete this person.", Toast.LENGTH_LONG).show()
                        }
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
                repository.setMemberActive(groupId, member, false) { result ->
                    if (isFinishing || isDestroyed) return@setMemberActive
                    result.onSuccess { loadGroupDetails(false) }
                        .onFailure { error ->
                            Log.w("GroupExpenses", "Soft remove member failed", error)
                            Toast.makeText(this, "Couldn't remove this person.", Toast.LENGTH_LONG).show()
                        }
                }
            }
            .show()
    }

    private fun showAddMemberDialog() {
        if (isPersonalGroup) return
        val nicknameInput = input(
            "Nickname (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val emailInput = input(
            "Email address",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nicknameInput, margins(bottom = 8))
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
                val email = emailInput.text.toString().trim()
                val normalizedEmail = email.lowercase(Locale.ROOT)
                val enteredNickname = nicknameInput.text.toString().trim()
                val nickname = enteredNickname.ifBlank { email.substringBefore('@') }
                val existingMemberByEmail = members.firstOrNull {
                    it.email?.trim()?.equals(email, ignoreCase = true) == true
                }
                val currentUser = FirebaseAuth.getInstance().currentUser
                val isOwnEmail = currentUser?.email?.trim()?.equals(email, ignoreCase = true) == true &&
                    currentGroup?.ownerUid == currentUser.uid
                val emailOnGroup = currentGroup?.memberEmails
                    ?.any { it.trim().equals(normalizedEmail, ignoreCase = true) } == true
                val nameExists = members.any { it.name.trim().equals(nickname, ignoreCase = true) }
                when {
                    !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                        emailInput.error = "Enter a valid email address"
                    nickname.length > 80 ->
                        nicknameInput.error = "Nickname must be 80 characters or fewer"
                    existingMemberByEmail != null && !existingMemberByEmail.isActive ->
                        emailInput.error = "This person was removed earlier. Use 'Add back' instead."
                    existingMemberByEmail != null || isOwnEmail || emailOnGroup ->
                        emailInput.error = "This user is already in the group"
                    nameExists ->
                        nicknameInput.error = "That name is already in this group"
                    else -> {
                        inviteButton.isEnabled = false
                        val inviteData = mapOf(
                            "to" to email,
                            "nickname" to nickname,
                            "groupName" to groupName
                        )
                        FirebaseFunctions.getInstance().apply {
                            if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                                useEmulator("10.0.2.2", 5001)
                            }
                        }.getHttpsCallable("sendGroupInvitation")
                            .call(inviteData)
                            .addOnSuccessListener { functionResult ->
                                val invitedUid = (functionResult.data as? Map<*, *>)
                                    ?.get("invitedUid") as? String
                                repository.addMember(groupId, email, nickname, invitedUid) { result ->
                                    if (isFinishing || isDestroyed) return@addMember
                                    result.onSuccess {
                                        dialog.dismiss()
                                        loadGroupDetails(false)
                                        Toast.makeText(
                                            this,
                                            "Invitation sent to $nickname",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }.onFailure { error ->
                                        inviteButton.isEnabled = true
                                        Log.w("GroupExpenses", "Could not save invited member", error)
                                        if (error is FirestoreExpenseRepository.DuplicateMemberException) {
                                            emailInput.error = error.message
                                            loadGroupDetails(false)
                                        } else {
                                            Toast.makeText(
                                                this,
                                                "Invitation was sent, but this person couldn't be added to the group.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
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
        val payer = activePayerMembers.getOrNull(payerInput.selectedItemPosition) ?: return
        repository.addExpense(
            groupId = groupId,
            paidByMemberId = payer.id,
            paidByUserUid = paidByUidFor(payer),
            amount = amount,
            category = categoryInput.selectedItem.toString(),
            note = noteInput.text.toString().trim(),
            date = today()
        ) { result ->
            if (isFinishing || isDestroyed) return@addExpense
            result.onSuccess {
                amountInput.text.clear()
                noteInput.text.clear()
                categoryInput.setSelection(0)
                loadGroupDetails(false)
            }.onFailure { error ->
                Log.w("GroupExpenses", "Add expense failed", error)
                Toast.makeText(this, "Couldn't save expense to Firestore.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun renderDetails(loadedMembers: List<GroupMember>, expenses: List<Expense>) {
        val month = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        val monthExpenses = expenses.filter { it.date.startsWith(month) }
        summaryText.text = "₹${formatAmount(monthExpenses.sumOf { it.amount })}"
        summaryPeriod.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())

        renderMembers(loadedMembers)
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
                activeMembers.map { displayMemberName(it) }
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
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                val updatedAmount = amount.text.toString().trim().toDoubleOrNull()
                if (updatedAmount == null || updatedAmount <= 0.0) {
                    amount.error = "Enter an amount greater than zero"
                } else {
                    val selectedPayer = activeMembers.getOrNull(payer.selectedItemPosition)
                    if (selectedPayer == null) {
                        amount.error = "Add a person to this group first"
                        return@setOnClickListener
                    }
                    saveButton.isEnabled = false
                    repository.updateExpense(expense.copy(
                        paidByMemberId = selectedPayer.id,
                        paidByUserUid = paidByUidFor(selectedPayer),
                        amount = updatedAmount,
                        category = category.selectedItem.toString(),
                        note = note.text.toString().trim()
                    )) { result ->
                        if (isFinishing || isDestroyed) return@updateExpense
                        result.onSuccess {
                            dialog.dismiss()
                            loadGroupDetails(false)
                        }.onFailure { error ->
                            saveButton.isEnabled = true
                            Log.w("GroupExpenses", "Update expense failed", error)
                            Toast.makeText(this, "Couldn't update expense.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun confirmDelete(expense: Expense) {
        AlertDialog.Builder(this).setMessage("Delete this expense?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                repository.deleteExpense(groupId, expense.id) { result ->
                    if (isFinishing || isDestroyed) return@deleteExpense
                    result.onSuccess { loadGroupDetails(false) }
                        .onFailure { error ->
                            Log.w("GroupExpenses", "Delete expense failed", error)
                            Toast.makeText(this, "Couldn't delete expense.", Toast.LENGTH_LONG).show()
                        }
                }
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
