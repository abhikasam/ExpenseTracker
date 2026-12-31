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
import android.widget.EditText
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

class MemberDetailsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
        const val EXTRA_MEMBER_ID = "member_id"
    }

    private var groupId: String = ""
    private var groupName: String = ""
    private var memberId: String = ""
    private var currentGroup: ExpenseGroup? = null
    private var allMembers: List<GroupMember> = emptyList()
    private var allExpenses: List<Expense> = emptyList()
    private var currentMember: GroupMember? = null

    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var deleteIconButton: ImageView
    private lateinit var summaryTotalText: TextView
    private lateinit var summaryMetaText: TextView
    private lateinit var transactionsList: LinearLayout
    private var screenCreated = false

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val red get() = themePalette.dangerText
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        memberId = intent.getStringExtra(EXTRA_MEMBER_ID).orEmpty()
        if (groupId.isBlank() || memberId.isBlank()) {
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
        if (screenCreated) {
            loadDetails()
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
            addView(label("Loading…", 15f, muted, false))
        }
        setContentView(loading)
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
            setPadding(dp(20), dp(8), dp(20), dp(30))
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
                dp(30) + insets.bottom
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

        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleText = label("", 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleText = label(groupName, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleStack.addView(titleText)
        titleStack.addView(subtitleText)
        topRow.addView(
            titleStack,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(8)
            }
        )

        val chartIconButton = ImageView(this).apply {
            setImageDrawable(
                ExpenseSubcategories.iconDrawable(
                    "M11,3.05V11H18.95A8,8 0 1,1 11,3.05ZM13,3.05A8,8 0 0,1 18.95,9H13Z",
                    accent
                )
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(themePalette.surface, 20, line)
            contentDescription = "View member spending charts"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val memberName = currentMember?.let {
                    ExpenseRowUi.displayMemberName(currentGroup, it)
                }.orEmpty()
                startActivity(
                    Intent(this@MemberDetailsActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FILTER_MEMBER_ID, memberId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FILTER_MEMBER_NAME, memberName)
                )
            }
        }
        topRow.addView(
            chartIconButton,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginEnd = dp(8)
            }
        )

        deleteIconButton = iconButton(
            pathData = "M4,7H20M9,7V4H15V7M6,7L7,20A1.5,1.5 0 0,0 8.5,21.5H15.5A1.5,1.5 0 0,0 17,20L18,7M10,11V17M14,11V17",
            tintColor = red,
            bgColor = themePalette.dangerBg,
            strokeColor = themePalette.dangerBorder,
            description = "Delete person"
        ) {
            currentMember?.let { confirmDeleteMember(it) }
        }
        topRow.addView(deleteIconButton, LinearLayout.LayoutParams(dp(40), dp(40)))

        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(20))
            background = rounded(green, 24)
        }
        hero.addView(label("TOTAL PAID", 12f, themePalette.primaryOnDarkMuted, true))
        summaryTotalText = label("₹0.00", 34f, Color.WHITE, true).apply {
            setPadding(0, dp(10), 0, dp(4))
        }
        hero.addView(summaryTotalText)
        summaryMetaText = label("", 13f, themePalette.primaryOnDarkMuted, false)
        hero.addView(summaryMetaText)
        content.addView(hero, margins(bottom = 22))

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(
            label("Splits & expenses", 19f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        heading.addView(label("Tap to edit", 12f, muted, false))
        content.addView(heading, margins(bottom = 12))

        transactionsList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(transactionsList)

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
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
                val member = details.members.firstOrNull { it.id == memberId }
                if (member == null) {
                    Toast.makeText(this, "This person is no longer in the group.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                currentGroup = details.group
                groupName = details.group.name
                allMembers = details.members
                allExpenses = details.expenses
                currentMember = member
                if (!screenCreated) {
                    createScreen()
                    screenCreated = true
                }
                renderMemberDetails(member, details.members, details.expenses, details.families)
            }.onFailure { error ->
                Log.w("MemberDetailsActivity", "Could not load member details", error)
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "Couldn't load member details.",
                    Toast.LENGTH_LONG
                ).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun renderMemberDetails(
        member: GroupMember,
        members: List<GroupMember>,
        expenses: List<Expense>,
        families: List<GroupFamily> = emptyList()
    ) {
        val isPersonal = currentGroup?.isPersonal == true
        val isOwner = currentGroup?.ownerUid == FirebaseAuth.getInstance().currentUser?.uid
        val canManageMembers = !isPersonal && isOwner
        val shownName = ExpenseRowUi.displayMemberName(currentGroup, member)
        titleText.text = shownName
        subtitleText.text = listOfNotNull(
            groupName.ifBlank { null },
            member.email?.takeIf { it.isNotBlank() && !isPersonal }
                ?: member.phone?.takeIf { it.isNotBlank() && !isPersonal }
        ).joinToString(" · ")

        val memberNames = buildMap {
            members.forEach { m ->
                put(m.id, ExpenseRowUi.displayMemberName(currentGroup, m))
            }
            families.forEach { fam ->
                put(MultiFamilyHelper.familyTargetId(fam.id), fam.name)
            }
        }
        val memberTransactions = ExpenseRowUi.groupExpensesForDisplay(expenses)
            .filter { items ->
                items.any { exp ->
                    exp.paidByMemberId == member.id ||
                        exp.resolvedPayers.any { p -> p.memberId == member.id } ||
                        exp.splitShares.any { share -> share.memberId == member.id }
                }
            }
        val canDeleteMember = canManageMembers &&
            deleteBlockReason(member, members, expenses) == null
        deleteIconButton.visibility = if (canDeleteMember) View.VISIBLE else View.GONE

        val splitOrSharedCount = memberTransactions.count {
            it.size > 1 || it.first().resolvedType != EXPENSE_TYPE_INDIVIDUAL
        }

        summaryTotalText.text = "₹${formatAmount(member.contribution)}"
        val txLabel = if (memberTransactions.size == 1) "1 expense" else "${memberTransactions.size} expenses"
        val groupLabel = if (splitOrSharedCount == 1) "1 shared/split" else "$splitOrSharedCount shared/split"
        summaryMetaText.text = "$txLabel · $groupLabel"

        transactionsList.removeAllViews()
        if (memberTransactions.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(17), dp(22), dp(17), dp(22))
                background = rounded(themePalette.surface, 20, line)
                addView(label("No splits or expenses yet", 16f, ink, true))
                addView(label("Expenses $shownName contributes to will appear here.", 13f, muted, false).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(5), 0, 0)
                })
            }
            transactionsList.addView(empty)
        } else {
            val familyTagsMap = ExpenseRowUi.buildFamilyNameByTargetId(currentGroup, members, families)
            memberTransactions.forEach { items ->
                val row = ExpenseRowUi.buildTransactionRow(
                    activity = this,
                    items = items,
                    memberNames = memberNames,
                    focusMemberId = member.id,
                    showMemberTags = !isPersonal && (members.size > 1 || (currentGroup?.isMultiFamily == true && families.size > 1)),
                    auditSummary = ExpenseRowUi.buildAuditSummaryLine(currentGroup, members, items),
                    targetFamilyNames = familyTagsMap
                ) {
                    ExpenseRowUi.showItemOptions(
                        activity = this,
                        repository = repository,
                        group = currentGroup,
                        groupId = groupId,
                        items = items,
                        memberNames = memberNames,
                        members = members,
                        onChanged = { loadDetails() }
                    )
                }
                transactionsList.addView(row, margins(bottom = 9))
            }
        }
    }

    private fun showEditMemberDialog(member: GroupMember) {
        fun field(hintText: String, inputTypeValue: Int, initialValue: String?) = EditText(this).apply {
            hint = hintText
            inputType = inputTypeValue
            isSingleLine = true
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(themePalette.canvas, 14, line)
            initialValue?.let { setText(it) }
        }
        val nameInput = field("Name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, member.name)
        val phoneInput = field("Phone number (optional)", InputType.TYPE_CLASS_PHONE, member.phone)
        val emailInput = field(
            "Email address (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            member.email
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, margins(bottom = 8))
            addView(phoneInput, margins(bottom = 8))
            addView(emailInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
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
                val duplicateName = allMembers.any {
                    it.id != member.id && it.name.trim().equals(newName, ignoreCase = true)
                }
                val duplicatePhone = newPhone.isNotBlank() && allMembers.any {
                    it.id != member.id && it.phone?.trim() == newPhone
                }
                val duplicateEmail = newEmail.isNotBlank() && allMembers.any {
                    it.id != member.id && it.email?.trim()?.equals(newEmail, ignoreCase = true) == true
                }
                when {
                    newName.isBlank() -> nameInput.error = "Enter a name"
                    newName.length > 80 -> nameInput.error = "Name must be 80 characters or fewer"
                    duplicateName -> nameInput.error = "That name is already in this group"
                    newPhone.length > 24 -> phoneInput.error = "Phone number must be 24 characters or fewer"
                    duplicatePhone -> phoneInput.error = "This phone number is already in the group"
                    newEmail.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(newEmail).matches() ->
                        emailInput.error = "Enter a valid email address"
                    duplicateEmail -> emailInput.error = "This email is already in the group"
                    else -> {
                        saveButton.isEnabled = false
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
                                loadDetails()
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("MemberDetailsActivity", "Update member failed", error)
                                nameInput.error = "Couldn't update this person."
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun isMemberInAnyTransaction(memberId: String, expenses: List<Expense>): Boolean =
        expenses.any { exp ->
            exp.paidByMemberId == memberId ||
                exp.resolvedPayers.any { it.memberId == memberId } ||
                exp.splitShares.any { it.memberId == memberId }
        }

    private fun computeSplitNetForMember(memberId: String, expenses: List<Expense>): Double {
        var net = 0.0
        expenses.forEach { exp ->
            if (exp.resolvedType != EXPENSE_TYPE_SPLIT || exp.splitShares.isEmpty()) return@forEach
            exp.resolvedPayers.filter { it.memberId == memberId }.forEach { net += it.amount }
            exp.splitShares.filter { it.memberId == memberId }.forEach { net -= it.amount }
        }
        return net
    }

    private fun deleteBlockReason(
        member: GroupMember,
        members: List<GroupMember>,
        expenses: List<Expense>
    ): String? {
        if (members.size <= 1) return "Keep at least one person in the group."
        if (member.id == currentGroup?.ownerUid || member.id == "owner") {
            return "The group owner can't be deleted."
        }
        if (isMemberInAnyTransaction(member.id, expenses) || kotlin.math.abs(member.contribution) > 0.009) {
            return "Can't delete ${member.name}: they are part of an expense or split."
        }
        val net = computeSplitNetForMember(member.id, expenses)
        if (net < -0.009) return "Can't delete ${member.name}: they still owe money."
        if (net > 0.009) return "Can't delete ${member.name}: others still owe them money."
        return null
    }

    private fun confirmDeleteMember(member: GroupMember) {
        val reason = deleteBlockReason(member, allMembers, allExpenses)
        if (reason != null) {
            AlertDialog.Builder(this)
                .setMessage(reason)
                .setPositiveButton("OK", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Delete ${member.name}?")
            .setMessage("Delete ${member.name} from this group? They have no expenses, no splits, and no pending balances.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                repository.deleteMemberPermanently(groupId, member) { result ->
                    if (isFinishing || isDestroyed) return@deleteMemberPermanently
                    result.onSuccess {
                        Toast.makeText(this, "${member.name} deleted", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        Log.w("MemberDetailsActivity", "Delete member failed", error)
                        Toast.makeText(this, "Couldn't delete this person.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun iconButton(
        pathData: String,
        tintColor: Int,
        bgColor: Int,
        strokeColor: Int?,
        description: String,
        onClick: () -> Unit
    ) = ImageView(this).apply {
        setImageDrawable(ExpenseSubcategories.iconDrawable(pathData, tintColor))
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = rounded(bgColor, 14, strokeColor)
        contentDescription = description
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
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
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
