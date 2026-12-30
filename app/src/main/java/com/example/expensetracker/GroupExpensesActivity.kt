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

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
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
        if (isPersonalGroup) {
            actionsRow.addView(
                addExpenseButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        } else {
            actionsRow.addView(
                addExpenseButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6)
                }
            )
            val addSplitButton = Button(this).apply {
                text = "Add Split"
                isAllCaps = false
                textSize = 15f
                setTextColor(green)
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(Color.WHITE, 14, green)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    startActivity(
                        Intent(this@GroupExpensesActivity, AddSplitActivity::class.java)
                            .putExtra(AddSplitActivity.EXTRA_GROUP_ID, groupId)
                            .putExtra(AddSplitActivity.EXTRA_GROUP_NAME, groupName)
                    )
                }
            }
            actionsRow.addView(
                addSplitButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(6)
                }
            )
        }
        content.addView(actionsRow, margins(bottom = 24))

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
        if (activeMembers.isEmpty()) {
            // Keep screen interactive even if all members are somehow inactive.
            membersContainer.addView(label("Add an active person to record expenses.", 12f, muted, false))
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
            .setTitle("Add person")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add", null)
            .create()
        dialog.setOnShowListener {
            val addButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            addButton.setOnClickListener {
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
                        addButton.isEnabled = false
                        repository.addMember(groupId, email, nickname) { result ->
                            if (isFinishing || isDestroyed) return@addMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                                sendInviteEmailAfterAdd(email, nickname)
                            }.onFailure { error ->
                                addButton.isEnabled = true
                                Log.w("GroupExpenses", "Could not add member to group", error)
                                if (error is FirestoreExpenseRepository.DuplicateMemberException) {
                                    emailInput.error = error.message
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
            val displayItems = groupExpensesForDisplay(expenses)
            displayItems.forEach { item ->
                val row = if (item.size > 1 || item.first().splitId != null) {
                    splitExpenseRow(item)
                } else {
                    expenseRow(item.first())
                }
                expenseList.addView(row, margins(bottom = 9))
            }
        }
    }

    private fun groupExpensesForDisplay(expenses: List<Expense>): List<List<Expense>> {
        val grouped = LinkedHashMap<String, MutableList<Expense>>()
        expenses.forEach { expense ->
            val key = expense.splitId?.takeIf { it.isNotBlank() }?.let { "split:$it" }
                ?: "single:${expense.id}"
            grouped.getOrPut(key) { mutableListOf() } += expense
        }
        return grouped.values.toList()
    }

    private fun splitExpenseRow(items: List<Expense>): LinearLayout {
        val first = items.first()
        val total = items.sumOf { it.amount }
        val contributorNames = items
            .map { memberNames[it.paidByMemberId] ?: "Unknown" }
            .distinct()
        return buildExpenseRow(
            category = first.category,
            isSplit = true,
            memberTags = contributorNames,
            note = first.note,
            date = first.date,
            totalAmount = total
        ) { showSplitOptions(items) }
    }

    private fun showSplitOptions(items: List<Expense>) {
        val first = items.first()
        val total = items.sumOf { it.amount }
        AlertDialog.Builder(this)
            .setTitle("${first.category} (Split · ₹${formatAmount(total)})")
            .setItems(arrayOf("View contributions", "Delete split")) { _, choice ->
                if (choice == 0) {
                    showSplitContributionsDialog(items)
                } else {
                    confirmDeleteSplit(items)
                }
            }
            .show()
    }

    private fun showSplitContributionsDialog(items: List<Expense>) {
        val labels = items.map { entry ->
            val payerName = memberNames[entry.paidByMemberId] ?: "Unknown"
            "$payerName · ₹${formatAmount(entry.amount)}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Split contributions")
            .setItems(labels) { _, index ->
                showEditDialog(items[index])
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun confirmDeleteSplit(items: List<Expense>) {
        AlertDialog.Builder(this)
            .setMessage("Delete this entire split expense (${items.size} contributions)?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                repository.deleteSplitExpenses(groupId, items.map { it.id }) { result ->
                    if (isFinishing || isDestroyed) return@deleteSplitExpenses
                    result.onSuccess { loadGroupDetails(false) }
                        .onFailure { error ->
                            Log.w("GroupExpenses", "Delete split failed", error)
                            Toast.makeText(this, "Couldn't delete split.", Toast.LENGTH_LONG).show()
                        }
                }
            }
            .show()
    }

    private fun expenseRow(expense: Expense): LinearLayout {
        val payerName = memberNames[expense.paidByMemberId] ?: "Unknown"
        return buildExpenseRow(
            category = expense.category,
            isSplit = false,
            memberTags = listOf(payerName),
            note = expense.note,
            date = expense.date,
            totalAmount = expense.amount
        ) { showExpenseOptions(expense) }
    }

    private fun buildExpenseRow(
        category: String,
        isSplit: Boolean,
        memberTags: List<String>,
        note: String,
        date: String,
        totalAmount: Double,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(13), dp(15), dp(13))
            background = rounded(Color.WHITE, 18, line)
            isClickable = true
            isFocusable = true
        }
        val badgeColor = categoryColor(category)
        row.addView(TextView(this).apply {
            text = categoryMark(category)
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
        details.addView(label(category, 15f, ink, true))

        val tagsContainer = createTagWrapLayout().apply {
            setPadding(0, dp(5), 0, 0)
        }
        val typeTag = if (isSplit) {
            tagView("SPLIT", green, Color.rgb(227, 241, 234))
        } else {
            tagView("INDIVIDUAL", Color.rgb(47, 102, 144), Color.rgb(230, 240, 247))
        }
        tagsContainer.addView(typeTag)

        memberTags.forEach { memberName ->
            val isRemoved = memberName.endsWith("(removed)")
            val tagTextColor = if (isRemoved) Color.rgb(183, 55, 62) else Color.rgb(138, 90, 43)
            val tagBgColor = if (isRemoved) Color.rgb(253, 236, 236) else Color.rgb(244, 236, 226)
            tagsContainer.addView(tagView(memberName, tagTextColor, tagBgColor))
        }
        details.addView(tagsContainer, matchWrap())

        if (note.isNotBlank()) {
            details.addView(label(note, 12f, muted, false).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }.also { it.setPadding(0, dp(5), 0, 0) })
        }

        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val rightColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        val endWrap = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.END
        }
        rightColumn.addView(label(displayDate(date), 11f, muted, false).apply {
            gravity = Gravity.END
        }, endWrap)
        rightColumn.addView(label("₹${formatAmount(totalAmount)}", 15f, ink, true).apply {
            gravity = Gravity.END
            setPadding(0, dp(4), 0, 0)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.END
        })
        row.addView(rightColumn)
        row.setOnClickListener { onClick() }
        return row
    }

    private fun tagView(textValue: String, textColor: Int, bgColor: Int) = TextView(this).apply {
        text = textValue
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(textColor)
        setPadding(dp(7), dp(2), dp(7), dp(2))
        background = rounded(bgColor, 6)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun createTagWrapLayout(): ViewGroup {
        val horizontalGap = dp(5)
        val verticalGap = dp(4)
        return object : ViewGroup(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
                var lineWidth = 0
                var lineHeight = 0
                var totalHeight = paddingTop + paddingBottom
                var maxLineWidth = 0
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    measureChild(child, widthMeasureSpec, heightMeasureSpec)
                    val cw = child.measuredWidth
                    val ch = child.measuredHeight
                    if (lineWidth > 0 && maxWidth > 0 && lineWidth + horizontalGap + cw > maxWidth) {
                        maxLineWidth = maxOf(maxLineWidth, lineWidth)
                        totalHeight += lineHeight + verticalGap
                        lineWidth = cw
                        lineHeight = ch
                    } else {
                        if (lineWidth > 0) lineWidth += horizontalGap
                        lineWidth += cw
                        lineHeight = maxOf(lineHeight, ch)
                    }
                }
                if (childCount > 0) {
                    maxLineWidth = maxOf(maxLineWidth, lineWidth)
                    totalHeight += lineHeight
                }
                setMeasuredDimension(
                    resolveSize(maxLineWidth + paddingLeft + paddingRight, widthMeasureSpec),
                    resolveSize(totalHeight, heightMeasureSpec)
                )
            }

            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                val maxWidth = r - l - paddingLeft - paddingRight
                var x = paddingLeft
                var y = paddingTop
                var lineHeight = 0
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    val cw = child.measuredWidth
                    val ch = child.measuredHeight
                    if (x > paddingLeft && maxWidth > 0 && x - paddingLeft + cw > maxWidth) {
                        x = paddingLeft
                        y += lineHeight + verticalGap
                        lineHeight = 0
                    }
                    child.layout(x, y, x + cw, y + ch)
                    x += cw + horizontalGap
                    lineHeight = maxOf(lineHeight, ch)
                }
            }
        }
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
