package com.example.expensetracker

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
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
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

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
    private var toggleAllHeaderBtn: TextView? = null
    private lateinit var summaryText: TextView
    private lateinit var summaryPeriod: TextView
    private lateinit var heroStatCountValue: TextView
    private lateinit var heroStatPeopleLabel: TextView
    private lateinit var heroStatPeopleValue: TextView
    private lateinit var heroStatAvgValue: TextView
    private lateinit var categoryBreakdown: LinearLayout
    private lateinit var expensesCountBadge: TextView
    private lateinit var expensesSeeAllPill: TextView
    private lateinit var expenseList: LinearLayout
    private lateinit var fabAddSettlement: LinearLayout
    private var screenCreated = false

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val subtle get() = themePalette.subtle
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val surface get() = themePalette.surface
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line
    private val oweRed get() = themePalette.dangerText
    private val oweBg get() = themePalette.dangerBg
    private val oweBorder get() = themePalette.dangerBorder
    private val indianLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()

    private fun primaryRipple(alpha: Int = 24): Int =
        Color.argb(alpha, Color.red(green), Color.green(green), Color.blue(green))

    private val ICON_BACK = "M15,6L9,12L15,18"
    private val ICON_HISTORY = "M12,8V12L15,14M3,12A9,9 0 1,0 5.64,5.64L3,8M3,3V8H8"
    private val ICON_CHART = "M11,3.05V11H18.95A8,8 0 1,1 11,3.05ZM13,3.05A8,8 0 0,1 18.95,9H13Z"
    private val ICON_DOWNLOAD = "M12,3V15M7,10L12,15L17,10M4,17V19A2,2 0 0,0 6,21H18A2,2 0 0,0 20,19V17"
    private val ICON_MORE = "M12,6A1.2,1.2 0 1,1 12,5.99M12,12A1.2,1.2 0 1,1 12,11.99M12,18A1.2,1.2 0 1,1 12,17.99"
    private val ICON_PLUS = "M12,5V19M5,12H19"
    private val ICON_SETTLE = "M7,10L3,14L7,18M3,14H15M17,6L21,10L17,14M21,10H9"
    private val ICON_CHEVRON_RIGHT = "M9,6L15,12L9,18"
    private val ICON_CHEVRON_DOWN = "M6,9L12,15L18,9"
    private val ICON_WALLET = "M4,7A2,2 0 0,1 6,5H18A2,2 0 0,1 20,7V17A2,2 0 0,1 18,19H6A2,2 0 0,1 4,17ZM15,12A1,1 0 1,0 15.01,12"
    private val ICON_PERSON = "M12,12A4,4 0 1,1 12,4A4,4 0 0,1 12,12ZM5,20A7,7 0 0,1 19,20"
    private val ICON_PHONE = "M6.6,10.8C8,13.6 10.4,16 13.2,17.4L15.4,15.2C15.7,14.9 16.1,14.8 16.5,14.9C17.6,15.3 18.8,15.5 20,15.5A1,1 0 0,1 21,16.5V20A1,1 0 0,1 20,21C10.6,21 3,13.4 3,4A1,1 0 0,1 4,3H7.5A1,1 0 0,1 8.5,4C8.5,5.2 8.7,6.4 9.1,7.5C9.2,7.9 9.1,8.3 8.8,8.6Z"
    private val ICON_MAIL = "M4,6H20A1,1 0 0,1 21,7V17A1,1 0 0,1 20,18H4A1,1 0 0,1 3,17V7A1,1 0 0,1 4,6ZM3,7L12,13L21,7"
    private val ICON_LEDGER = "M12,3L21,7.5L12,12L3,7.5ZM3,12.2L12,16.7L21,12.2M3,16.6L12,21.1L21,16.6"
    private val ICON_CHECK = "M5,13L9.5,17.5L19,7"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        if (groupId.isBlank()) {
            finish()
            return
        }
        AppTheme.applySystemBars(this, themePalette)
        showLoadingScreen()
        loadGroupDetails(initialLoad = true)
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (::themePalette.isInitialized && AppTheme.syncOrRecreate(this, themePalette.signature)) return
        if (screenCreated) {
            loadGroupDetails(initialLoad = false)
        }
    }

    private fun showLoadingScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            root.setPadding(dp(20) + insets.left, dp(20) + insets.top, dp(20) + insets.right, dp(24) + insets.bottom)
            windowInsets
        }
        val topSkeleton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topSkeleton.addView(View(this).apply { background = rounded(themePalette.surfaceMuted, 20) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        topSkeleton.addView(View(this).apply { background = rounded(themePalette.surfaceMuted, 8) }, LinearLayout.LayoutParams(dp(150), dp(20)).apply { marginStart = dp(12) })
        root.addView(topSkeleton, margins(bottom = 18))
        root.addView(View(this).apply { background = rounded(themePalette.primaryLight, 24) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(156)).apply { bottomMargin = dp(14) })
        root.addView(View(this).apply { background = rounded(surface, 20, line) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(132)).apply { bottomMargin = dp(14) })
        root.addView(View(this).apply { background = rounded(surface, 20, line) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112)))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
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
                if (canDeleteGroup) {
                    val ownerEmailNow = currentUser.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                    val needsOwnerEmail = ownerEmailNow != null && selectedGroup.ownerEmail.isNullOrBlank()
                    val needsMemberCount = selectedGroup.memberCount != details.members.size
                    if (needsOwnerEmail || needsMemberCount) {
                        repository.syncGroupInviteMetadata(
                            groupId = selectedGroup.id,
                            ownerEmail = if (needsOwnerEmail) ownerEmailNow else null,
                            memberCount = details.members.size
                        )
                    }
                }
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
            setPadding(dp(24), dp(22), dp(24), dp(8))
            addView(label("Rename group", 19f, ink, true))
            addView(label("Update how this group appears to everyone.", 12.5f, muted, false), margins(top = 4, bottom = 14))
            addView(nameInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(muted)
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton?.setTextColor(accent)
            saveButton?.typeface = Typeface.DEFAULT_BOLD
            saveButton?.setOnClickListener {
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

    private fun confirmDisconnectFromGroup() {
        val user = FirebaseAuth.getInstance().currentUser
        val userEmail = user?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (canDeleteGroup || isPersonalGroup || userEmail.isBlank()) return
        val group = currentGroup ?: return

        AlertDialog.Builder(this)
            .setTitle("Disconnect from $groupName?")
            .setMessage(
                "You will no longer see or access this group until the owner invites you again.\n\n" +
                    "Existing expenses and splits in the group will stay intact."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Disconnect") { _, _ ->
                repository.disconnectFromGroup(groupId, userEmail) { result ->
                    if (isFinishing || isDestroyed) return@disconnectFromGroup
                    result.onSuccess {
                        if (group.ownerUid.isNotBlank() && group.ownerUid != user?.uid) {
                            val actorLabel = user?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: userEmail
                            repository.sendInAppNotification(
                                recipientUids = listOf(group.ownerUid),
                                type = "invite_response",
                                title = "Member disconnected",
                                body = "$actorLabel left $groupName",
                                groupId = groupId,
                                groupName = groupName
                            )
                        }
                        Toast.makeText(this, "Disconnected from $groupName", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        Log.w("GroupExpenses", "Could not disconnect from group $groupId", error)
                        Toast.makeText(
                            this,
                            "Couldn't disconnect right now. Please try again.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .show()
    }

    private fun createScreen() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(canvas)
        }
        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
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
            setPadding(dp(20), dp(6), dp(20), dp(104))
        }

        // Top navigation bar
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_BACK, ink))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(11), dp(11), dp(11), dp(11))
                background = rippleOval(surface, line, primaryRipple(24))
                elevation = dp(1).toFloat()
                contentDescription = "Back to groups"
                isClickable = true
                isFocusable = true
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )

        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            if (canDeleteGroup) {
                isClickable = true
                isFocusable = true
                contentDescription = "Edit group name"
                setOnClickListener { showEditGroupNameDialog() }
            }
        }
        groupTitleText = label(groupName, 21f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleStack.addView(groupTitleText)
        val groupTypeLabel = when {
            isPersonalGroup -> "Personal"
            isMultiFamilyGroup -> "Ledger group"
            else -> "Shared group"
        }
        titleStack.addView(
            label(groupTypeLabel, 11.5f, muted, false).apply {
                setPadding(0, dp(1), 0, 0)
                maxLines = 1
            }
        )
        topRow.addView(titleStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        activityIconButton = ImageView(this).apply {
            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_HISTORY, muted))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rippleOval(surface, line, primaryRipple(24))
            elevation = dp(1).toFloat()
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
        topRow.addView(
            activityIconButton,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) }
        )

        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHART, accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = rippleOval(surface, line, primaryRipple(24))
                elevation = dp(1).toFloat()
                contentDescription = "View spending charts"
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val intent = Intent(this@GroupExpensesActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
                    activeFilter.putIntoIntent(intent)
                    startActivity(intent)
                }
            },
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) }
        )

        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_DOWNLOAD, muted))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = rippleOval(surface, line, primaryRipple(24))
                elevation = dp(1).toFloat()
                contentDescription = "Download Excel report"
                isClickable = true
                isFocusable = true
                setOnClickListener { promptExcelExport() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )

        if (!isPersonalGroup) {
            topRow.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_MORE, ink))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = rippleOval(surface, line, primaryRipple(24))
                    elevation = dp(1).toFloat()
                    contentDescription = "Group options"
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { anchor ->
                        PopupMenu(this@GroupExpensesActivity, anchor).apply {
                            if (canDeleteGroup) {
                                menu.add("Rename group").setOnMenuItemClickListener {
                                    showEditGroupNameDialog()
                                    true
                                }
                                menu.add("Delete group").setOnMenuItemClickListener {
                                    confirmDeleteGroup()
                                    true
                                }
                            } else {
                                menu.add("Disconnect from group").setOnMenuItemClickListener {
                                    confirmDisconnectFromGroup()
                                    true
                                }
                            }
                        }.show()
                    }
                },
                LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(8) }
            )
        }
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        mainColumn.addView(pinnedHeader)

        // Hero overview card (matches MainActivity dashboard aesthetic)
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = HeroCardDrawable(green, themePalette.primaryMid, dp(24).toFloat())
            elevation = dp(4).toFloat()
            clipToOutline = true
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(
            label("TOTAL SPENT", 10.5f, themePalette.primaryOnDarkMuted, true).apply {
                letterSpacing = 0.08f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        summaryPeriod = label("", 11f, Color.WHITE, true).apply {
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = rounded(Color.argb(44, 255, 255, 255), 14)
        }
        heroTop.addView(summaryPeriod)
        hero.addView(heroTop)

        summaryText = label("₹0", 32f, Color.WHITE, true).apply {
            letterSpacing = -0.03f
            setPadding(0, dp(10), 0, dp(2))
        }
        hero.addView(summaryText)
        hero.addView(label("Recorded expenses for selected period", 12.5f, themePalette.primaryOnDarkSubtle, false))

        hero.addView(
            View(this).apply { setBackgroundColor(Color.argb(40, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(16)
                bottomMargin = dp(14)
            }
        )

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val (statCountCol, statCountVal) = buildHeroStat("EXPENSES", "0")
        heroStatCountValue = statCountVal
        val (statPeopleCol, statPeopleLbl, statPeopleVal) = buildHeroStatWithLabel(
            if (isMultiFamilyGroup) "SUB-GROUPS" else "PEOPLE",
            "0"
        )
        heroStatPeopleLabel = statPeopleLbl
        heroStatPeopleValue = statPeopleVal
        val (statAvgCol, statAvgVal) = buildHeroStat("AVG / EXPENSE", "₹0")
        heroStatAvgValue = statAvgVal

        statsRow.addView(statCountCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(statPeopleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(statAvgCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f))
        hero.addView(statsRow)
        content.addView(hero, margins(bottom = 14))

        // Date filter bar
        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            renderDetails(members, allExpenses)
        }
        filterBar.render(activeFilter)
        content.addView(filterContainer, margins(bottom = 16))

        // People / Families card
        val peopleCard = card()
        val peopleHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        peopleHeading.addView(
            label(if (isMultiFamilyGroup) "SUB-GROUPS" else "PEOPLE", 10.5f, muted, true).apply {
                letterSpacing = 0.08f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (isMultiFamilyGroup) {
            toggleAllHeaderBtn = TextView(this).apply {
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(muted)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = rippleRounded(surface, 14, line, primaryRipple(18))
                isClickable = true
                isFocusable = true
                visibility = View.GONE
            }
            peopleHeading.addView(
                toggleAllHeaderBtn,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )
        }
        peopleHeading.addView(
            TextView(this).apply {
                text = if (isMultiFamilyGroup) "+ Add" else "+ Add person"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setPadding(dp(11), dp(6), dp(11), dp(6))
                background = rippleRounded(themePalette.primaryLight, 14, themePalette.primaryBorder, primaryRipple(28))
                isClickable = true
                isFocusable = true
                visibility = if (canDeleteGroup) View.VISIBLE else View.GONE
                setOnClickListener {
                    if (isMultiFamilyGroup) showAddFamilyDialog() else showAddMemberDialog()
                }
            }
        )
        peopleCard.addView(peopleHeading)
        if (!isMultiFamilyGroup) {
            peopleCard.addView(
                label(
                    if (isPersonalGroup) "Only you can add expenses to this personal group."
                    else "Tap a person to inspect their expenses and balance.",
                    12f,
                    subtle,
                    false
                ).apply { setPadding(0, dp(5), 0, dp(12)) }
            )
        }
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        peopleCard.addView(membersContainer, if (isMultiFamilyGroup) margins(top = 10) else matchWrap())
        content.addView(peopleCard, margins(bottom = 16))

        // Spending by category card
        val breakdownCard = card().apply {
            background = rippleRounded(surface, 20, line, primaryRipple(20))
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
        breakdownHeading.addView(
            label("SPENDING BY CATEGORY", 10.5f, muted, true).apply {
                letterSpacing = 0.08f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val chartsPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(8), dp(5))
            background = rounded(themePalette.primaryLight, 12, themePalette.primaryBorder)
        }
        chartsPill.addView(label("Charts", 11.5f, accent, true))
        chartsPill.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHEVRON_RIGHT, accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginStart = dp(2) }
        )
        breakdownHeading.addView(chartsPill)
        breakdownCard.addView(breakdownHeading)
        categoryBreakdown = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        breakdownCard.addView(categoryBreakdown)
        content.addView(breakdownCard, margins(bottom = 22))

        // Recent expenses header
        val expensesHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        expensesHeading.addView(
            label("RECENT EXPENSES", 10.5f, muted, true).apply {
                letterSpacing = 0.08f
            }
        )
        expensesCountBadge = TextView(this).apply {
            text = "0"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(muted)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = rounded(themePalette.surfaceMuted, 10)
        }
        expensesHeading.addView(
            expensesCountBadge,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(7) }
        )
        expensesHeading.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        expensesSeeAllPill = TextView(this).apply {
            text = "See all"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rippleRounded(themePalette.primaryLight, 12, themePalette.primaryBorder, primaryRipple(28))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(
                    Intent(this@GroupExpensesActivity, AllExpensesActivity::class.java)
                        .putExtra(AllExpensesActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(AllExpensesActivity.EXTRA_GROUP_NAME, groupName)
                        .let { activeFilter.putIntoIntent(it) }
                )
            }
        }
        expensesHeading.addView(expensesSeeAllPill)
        content.addView(expensesHeading, margins(bottom = 10))

        expenseList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(expenseList)

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            val targetAlpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
            headerDivider.alpha = targetAlpha
        }
        mainColumn.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(
            mainColumn,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        // Pinned Extended FAB row (Add settlement + Add expense)
        val fabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fabAddSettlement = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(16), 0)
            background = rippleRounded(themePalette.primaryLight, 26, themePalette.primaryBorder, primaryRipple(32))
            elevation = dp(4).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Add settlement"
            visibility = if (isPersonalGroup) View.GONE else View.VISIBLE
            addView(
                ImageView(this@GroupExpensesActivity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_SETTLE, accent))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(6) }
            )
            addView(label("Add settlement", 13.5f, accent, true).apply { maxLines = 1 })
            setOnClickListener { openAddSettlementScreen() }
        }
        fabRow.addView(
            fabAddSettlement,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)).apply {
                marginEnd = dp(10)
            }
        )
        val fabAddExpense = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(18), 0)
            background = rippleRounded(green, 26, null, Color.argb(55, 255, 255, 255))
            elevation = dp(6).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Add expense"
            addView(
                ImageView(this@GroupExpensesActivity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PLUS, Color.WHITE))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
            )
            addView(label("Add expense", 13.5f, Color.WHITE, true).apply { maxLines = 1 })
            setOnClickListener { openAddExpenseScreen() }
        }
        fabRow.addView(
            fabAddExpense,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52))
        )
        val fabParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(16)
            bottomMargin = dp(20)
        }
        root.addView(fabRow, fabParams)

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
                dp(6),
                dp(20) + insets.right,
                dp(104) + insets.bottom
            )
            (fabRow.layoutParams as FrameLayout.LayoutParams).apply {
                rightMargin = dp(16) + insets.right
                bottomMargin = dp(20) + insets.bottom
                fabRow.layoutParams = this
            }
            windowInsets
        }

        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun buildHeroStat(title: String, initialValue: String): Pair<LinearLayout, TextView> {
        val (col, _, value) = buildHeroStatWithLabel(title, initialValue)
        return col to value
    }

    private fun buildHeroStatWithLabel(
        title: String,
        initialValue: String
    ): Triple<LinearLayout, TextView, TextView> {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val lbl = label(title, 9.5f, themePalette.primaryOnDarkMuted, true).apply {
            letterSpacing = 0.07f
        }
        val value = label(initialValue, 14.5f, Color.WHITE, true).apply {
            setPadding(0, dp(3), 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(lbl)
        col.addView(value)
        return Triple(col, lbl, value)
    }

    private fun heroStatDivider(): View = View(this).apply {
        setBackgroundColor(Color.argb(38, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
            marginStart = dp(10)
            marginEnd = dp(10)
        }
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
        membersContainer.removeAllViews()
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true

        fun buildMemberGrid(
            memberList: List<GroupMember>,
            showBalancePill: Boolean,
            horizontalPaddingDp: Int = 0,
            onAddClick: (() -> Unit)? = null
        ): LinearLayout {
            val grid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                if (horizontalPaddingDp > 0) {
                    setPadding(dp(horizontalPaddingDp), 0, dp(horizontalPaddingDp), 0)
                }
            }
            val totalSlots = memberList.size + if (onAddClick != null) 1 else 0
            if (totalSlots == 0) return grid

            val hasAnyTag = if (showBalancePill) {
                memberList.any { !it.includeInFamilySplit || abs(splitNetByMember[it.id] ?: 0.0) > 0.009 }
            } else {
                memberList.any { !it.includeInFamilySplit }
            }
            val tileHeightDp = if (hasAnyTag) 68 else 58
            val rowCount = (totalSlots + 1) / 2

            for (rowIdx in 0 until rowCount) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (colIdx in 0 until 2) {
                    val slotIdx = rowIdx * 2 + colIdx
                    val lp = LinearLayout.LayoutParams(0, dp(tileHeightDp), 1f).apply {
                        if (colIdx == 0) marginEnd = dp(4) else marginStart = dp(4)
                    }
                    when {
                        slotIdx < memberList.size -> {
                            val member = memberList[slotIdx]
                            val shownName = displayMemberName(member)
                            val paidForPeriod = expenses.sumOf { exp ->
                                if (exp.isSettlement) 0.0
                                else exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
                            }
                            val tile = LinearLayout(this).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                background = rippleRounded(surface, 13, line, primaryRipple(20))
                                isClickable = true
                                isFocusable = true
                                setOnClickListener {
                                    startActivity(
                                        Intent(this@GroupExpensesActivity, MemberDetailsActivity::class.java)
                                            .putExtra(MemberDetailsActivity.EXTRA_GROUP_ID, groupId)
                                            .putExtra(MemberDetailsActivity.EXTRA_GROUP_NAME, groupName)
                                            .putExtra(MemberDetailsActivity.EXTRA_MEMBER_ID, member.id)
                                    )
                                }
                            }
                            tile.addView(
                                TextView(this).apply {
                                    text = shownName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                                    textSize = 15f
                                    typeface = Typeface.DEFAULT_BOLD
                                    gravity = Gravity.CENTER
                                    setTextColor(accent)
                                    background = rippleOval(themePalette.primaryLight, null, primaryRipple(32))
                                    if (canDeleteGroup) {
                                        contentDescription = "Edit $shownName"
                                        isClickable = true
                                        isFocusable = true
                                        setOnClickListener { showEditMemberDialog(member) }
                                    }
                                },
                                LinearLayout.LayoutParams(dp(38), dp(38))
                            )
                            val infoCol = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(10), 0, 0, 0)
                            }
                            infoCol.addView(
                                label(shownName, 13f, ink, true).apply {
                                    maxLines = 1
                                    ellipsize = TextUtils.TruncateAt.END
                                }
                            )
                            infoCol.addView(
                                label(
                                    formatRupeeCompact(paidForPeriod),
                                    12f,
                                    if (paidForPeriod > 0.0) accent else subtle,
                                    true
                                ).apply {
                                    maxLines = 1
                                    ellipsize = TextUtils.TruncateAt.END
                                    setPadding(0, dp(1), 0, 0)
                                }
                            )
                            if (!member.includeInFamilySplit && (!showBalancePill || abs(splitNetByMember[member.id] ?: 0.0) <= 0.009)) {
                                infoCol.addView(
                                    label("Excluded", 9.5f, muted, false).apply {
                                        maxLines = 1
                                    }
                                )
                            } else if (showBalancePill) {
                                val net = splitNetByMember[member.id] ?: 0.0
                                if (net < -0.009) {
                                    infoCol.addView(
                                        label("Owes ${formatRupeeCompact(-net)}", 9.5f, oweRed, true).apply {
                                            maxLines = 1
                                            ellipsize = TextUtils.TruncateAt.END
                                        }
                                    )
                                } else if (net > 0.009) {
                                    infoCol.addView(
                                        label("Gets ${formatRupeeCompact(net)}", 9.5f, accent, true).apply {
                                            maxLines = 1
                                            ellipsize = TextUtils.TruncateAt.END
                                        }
                                    )
                                }
                            }
                            tile.addView(infoCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                            row.addView(tile, lp)
                        }
                        slotIdx == memberList.size && onAddClick != null -> {
                            val addTile = LinearLayout(this).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                background = rippleRounded(
                                    themePalette.primaryLight,
                                    13,
                                    themePalette.primaryBorder,
                                    primaryRipple(26)
                                )
                                isClickable = true
                                isFocusable = true
                                contentDescription = "Add member"
                                setOnClickListener { onAddClick() }
                            }
                            addTile.addView(
                                ImageView(this).apply {
                                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PLUS, accent))
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    setPadding(dp(9), dp(9), dp(9), dp(9))
                                    background = GradientDrawable().apply {
                                        shape = GradientDrawable.OVAL
                                        setColor(surface)
                                    }
                                },
                                LinearLayout.LayoutParams(dp(34), dp(34))
                            )
                            addTile.addView(
                                label("Add member", 12.5f, accent, true).apply {
                                    setPadding(dp(10), 0, 0, 0)
                                    maxLines = 1
                                    ellipsize = TextUtils.TruncateAt.END
                                }
                            )
                            row.addView(addTile, lp)
                        }
                        else -> {
                            row.addView(View(this), lp)
                        }
                    }
                }
                grid.addView(row, margins(bottom = if (rowIdx < rowCount - 1) 8 else 0))
            }
            return grid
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
                toggleAllHeaderBtn?.visibility = View.GONE
                membersContainer.addView(label("Tap + Add to create your first sub-group.", 13f, muted, false))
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

                val toggleAllBtn = toggleAllHeaderBtn
                toggleAllBtn?.visibility = View.VISIBLE
                fun updateToggleAllLabel() {
                    val allExpanded = buckets.isNotEmpty() && buckets.all { it.key in expandedFamilyKeys }
                    toggleAllBtn?.text = if (allExpanded) "Collapse all" else "Expand all"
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
                toggleAllBtn?.setOnClickListener {
                    val shouldExpand = !buckets.all { it.key in expandedFamilyKeys }
                    if (shouldExpand) {
                        expandedFamilyKeys.addAll(buckets.map { it.key })
                    } else {
                        expandedFamilyKeys.clear()
                    }
                    familyCardViews.forEach { cv -> applyCardState(cv, shouldExpand, animate = true) }
                    updateToggleAllLabel()
                }

                buckets.forEachIndexed { bIdx, bucket ->
                    val famCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(10), 0, dp(12))
                        background = rounded(themePalette.canvas, 16, line)
                    }
                    val famHeader = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), 0, dp(8), 0)
                    }
                    val isCollapsed = bucket.key !in expandedFamilyKeys

                    val openFamilyDetails = {
                        startActivity(
                            Intent(this@GroupExpensesActivity, FamilyDetailsActivity::class.java)
                                .putExtra(FamilyDetailsActivity.EXTRA_GROUP_ID, groupId)
                                .putExtra(FamilyDetailsActivity.EXTRA_GROUP_NAME, groupName)
                                .putExtra(FamilyDetailsActivity.EXTRA_FAMILY_KEY, bucket.key)
                                .putExtra(FamilyDetailsActivity.EXTRA_FAMILY_NAME, bucket.name)
                        )
                    }

                    val openAddMember = {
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

                    val famBadge = ImageView(this).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_LEDGER, accent))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        background = rounded(themePalette.primaryLight, 10)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { openFamilyDetails() }
                    }
                    famHeader.addView(famBadge, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) })

                    val famTitleCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { openFamilyDetails() }
                    }
                    famTitleCol.addView(
                        label(bucket.name, 15f, ink, true).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                    val fSum = summaryByName[bucket.name]
                    if (fSum != null && abs(fSum.netBalance) > 0.009) {
                        val isOwe = fSum.netBalance < -0.009
                        famTitleCol.addView(
                            TextView(this).apply {
                                text = if (isOwe) "Owes ${formatRupeeCompact(-fSum.netBalance)}"
                                else "Gets ${formatRupeeCompact(fSum.netBalance)}"
                                textSize = 10f
                                typeface = Typeface.DEFAULT_BOLD
                                setTextColor(if (isOwe) oweRed else accent)
                                setPadding(dp(6), dp(2), dp(6), dp(2))
                                background = rounded(
                                    if (isOwe) oweBg else themePalette.primaryLight,
                                    6,
                                    if (isOwe) oweBorder else themePalette.primaryBorder
                                )
                                maxLines = 1
                            },
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = dp(3) }
                        )
                    }
                    famHeader.addView(famTitleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(6)
                    })

                    val famPaid = fSum?.totalPaid ?: bucket.members.sumOf { m ->
                        expenses.sumOf { exp ->
                            if (exp.isSettlement) 0.0
                            else exp.resolvedPayers.filter { it.memberId == m.id }.sumOf { it.amount }
                        }
                    }
                    famHeader.addView(
                        label(formatRupeeCompact(famPaid), 14.5f, if (famPaid > 0.0) ink else subtle, true).apply {
                            setPadding(0, 0, dp(4), 0)
                        }
                    )

                    if (canDeleteGroup) {
                        famHeader.addView(
                            ImageView(this).apply {
                                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_MORE, muted))
                                scaleType = ImageView.ScaleType.FIT_CENTER
                                setPadding(dp(6), dp(6), dp(6), dp(6))
                                background = rippleOval(Color.TRANSPARENT, null, primaryRipple(24))
                                contentDescription = "${bucket.name} options"
                                isClickable = true
                                isFocusable = true
                                setOnClickListener { anchor ->
                                    PopupMenu(this@GroupExpensesActivity, anchor).apply {
                                        menu.add("Add member").setOnMenuItemClickListener {
                                            openAddMember()
                                            true
                                        }
                                        menu.add("Edit sub-group").setOnMenuItemClickListener {
                                            showEditFamilyDialog(bucket.family, bucket.name, bucket.members)
                                            true
                                        }
                                    }.show()
                                }
                            },
                            LinearLayout.LayoutParams(dp(28), dp(28))
                        )
                    }

                    val toggleBtn = ImageView(this).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHEVRON_DOWN, muted))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        background = rippleOval(Color.TRANSPARENT, null, primaryRipple(24))
                        rotation = if (isCollapsed) -90f else 0f
                        contentDescription = if (isCollapsed) "Expand ${bucket.name}" else "Collapse ${bucket.name}"
                        isClickable = true
                        isFocusable = true
                    }
                    famHeader.addView(toggleBtn, LinearLayout.LayoutParams(dp(28), dp(28)))

                    val headerLp = margins(bottom = if (isCollapsed) 0 else 10)
                    famCard.addView(famHeader, headerLp)

                    val membersBody = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        visibility = if (isCollapsed) View.GONE else View.VISIBLE
                    }
                    if (bucket.members.isEmpty() && !canDeleteGroup) {
                        membersBody.addView(
                            label("No members yet.", 12f, muted, false).apply {
                                setPadding(dp(12), dp(2), dp(12), 0)
                            }
                        )
                    } else {
                        membersBody.addView(
                            buildMemberGrid(
                                memberList = bucket.members,
                                showBalancePill = false,
                                horizontalPaddingDp = 12,
                                onAddClick = if (canDeleteGroup) openAddMember else null
                            ),
                            matchWrap()
                        )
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
                        margins(bottom = if (bIdx == buckets.lastIndex) 0 else 10)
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
                    background = rounded(themePalette.primaryLight, 12, themePalette.primaryBorder)
                }
                familyBox.addView(label("SUB-GROUP BALANCES · TAP TO SETTLE", 10f, accent, true).apply {
                    letterSpacing = 0.06f
                }, margins(bottom = 8))
                familySettlements.forEachIndexed { idx, fs ->
                    val fromBucket = bucketByDisplayName[fs.fromFamily]
                    val toBucket = bucketByDisplayName[fs.toFamily]
                    val lineRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(9), dp(8), dp(9))
                        background = rippleRounded(surface, 12, themePalette.primaryBorder, primaryRipple(20))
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
                    lineRow.addView(label(formatRupeeCompact(fs.amount), 13.5f, oweRed, true))
                    lineRow.addView(
                        ImageView(this).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHEVRON_RIGHT, accent))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginStart = dp(4) }
                    )
                    familyBox.addView(
                        lineRow,
                        margins(bottom = if (idx == familySettlements.lastIndex) 0 else 6)
                    )
                }
                membersContainer.addView(familyBox, margins(top = 8))
            }
        } else if (members.isEmpty()) {
            membersContainer.addView(label("Add people to track who paid.", 13f, muted, false))
        } else {
            val orderedMembers = ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, members)
            membersContainer.addView(
                buildMemberGrid(orderedMembers, showBalancePill = !isPersonalGroup),
                matchWrap()
            )
            if (settlements.isNotEmpty()) {
                val summaryBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(themePalette.surfaceMuted, 12, line)
                }
                summaryBox.addView(label("SPLIT BALANCES · TAP TO SETTLE", 10f, muted, true).apply {
                    letterSpacing = 0.06f
                }, margins(bottom = 8))
                settlements.forEachIndexed { index, settlement ->
                    val fromName = memberNamesMap[settlement.fromMemberId] ?: "Unknown"
                    val toName = memberNamesMap[settlement.toMemberId] ?: "Unknown"
                    val lineRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(9), dp(8), dp(9))
                        background = rippleRounded(surface, 12, line, primaryRipple(20))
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
                    lineRow.addView(label(formatRupeeCompact(settlement.amount), 13.5f, oweRed, true))
                    lineRow.addView(
                        ImageView(this).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHEVRON_RIGHT, accent))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginStart = dp(4) }
                    )
                    summaryBox.addView(
                        lineRow,
                        margins(bottom = if (index == settlements.lastIndex) 0 else 6)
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

    private fun buildDialogField(
        eyebrow: String,
        iconPath: String,
        hintText: String,
        inputTypeValue: Int,
        initialText: String? = null
    ): Pair<LinearLayout, EditText> {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        wrapper.addView(
            label(eyebrow, 10f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 6)
        )
        val iconView = ImageView(this).apply {
            setImageDrawable(ExpenseSubcategories.iconDrawable(iconPath, subtle))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(2))
            background = rounded(themePalette.canvas, 14, line)
        }
        val field = EditText(this).apply {
            hint = hintText
            inputType = inputTypeValue
            isSingleLine = true
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(subtle)
            background = null
            setPadding(dp(10), dp(12), 0, dp(12))
            if (!initialText.isNullOrEmpty()) {
                setText(initialText)
                setSelection(initialText.length)
            }
            setOnFocusChangeListener { _, hasFocus ->
                box.background = if (hasFocus) {
                    roundedStroke(surface, 14, accent, 1.5f)
                } else {
                    rounded(themePalette.canvas, 14, line)
                }
                iconView.setImageDrawable(
                    ExpenseSubcategories.iconDrawable(iconPath, if (hasFocus) accent else subtle)
                )
            }
        }
        box.addView(iconView, LinearLayout.LayoutParams(dp(18), dp(18)))
        box.addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrapper.addView(box, matchWrap())
        return wrapper to field
    }

    private fun buildToggleCard(
        title: String,
        subtitle: String,
        initialChecked: Boolean
    ): Pair<LinearLayout, () -> Boolean> {
        var checked = initialChecked
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isClickable = true
            isFocusable = true
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(10), 0)
        }
        val titleView = label(title, 13.5f, ink, true)
        val subView = label(subtitle, 11.5f, muted, false).apply { setPadding(0, dp(2), 0, 0) }
        textCol.addView(titleView)
        textCol.addView(subView)
        card.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val indicator = FrameLayout(this)
        val checkIcon = ImageView(this).apply {
            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHECK, Color.WHITE))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        indicator.addView(
            checkIcon,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        card.addView(indicator, LinearLayout.LayoutParams(dp(22), dp(22)))

        fun applyVisual() {
            card.background = if (checked) {
                RippleDrawable(
                    ColorStateList.valueOf(primaryRipple(20)),
                    roundedStroke(themePalette.primaryLight, 14, accent, 1.25f),
                    rounded(Color.WHITE, 14)
                )
            } else {
                rippleRounded(surface, 14, line, primaryRipple(16))
            }
            titleView.setTextColor(if (checked) accent else ink)
            indicator.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (checked) {
                    setColor(green)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dpFloat(1.5f), line)
                }
            }
            checkIcon.visibility = if (checked) View.VISIBLE else View.GONE
        }
        applyVisual()
        card.setOnClickListener {
            checked = !checked
            applyVisual()
        }
        return card to { checked }
    }

    private fun buildDialogActions(
        primaryText: String,
        onCancel: () -> Unit,
        neutralText: String? = null,
        onNeutral: (() -> Unit)? = null
    ): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (neutralText != null && onNeutral != null) {
            row.addView(
                TextView(this).apply {
                    text = neutralText
                    textSize = 13.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(oweRed)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rippleRounded(Color.TRANSPARENT, 12, null, Color.argb(24, 176, 49, 57))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onNeutral() }
                }
            )
        }
        row.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        row.addView(
            TextView(this).apply {
                text = "Cancel"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(muted)
                setPadding(dp(16), dp(11), dp(16), dp(11))
                background = rippleRounded(Color.TRANSPARENT, 14, null, primaryRipple(18))
                isClickable = true
                isFocusable = true
                setOnClickListener { onCancel() }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        )
        val primaryBtn = TextView(this).apply {
            text = primaryText
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(11), dp(20), dp(11))
            background = rippleRounded(green, 14, null, Color.argb(55, 255, 255, 255))
            isClickable = true
            isFocusable = true
        }
        row.addView(primaryBtn)
        return row to primaryBtn
    }

    private fun showAddFamilyDialog() {
        if (isPersonalGroup || !canDeleteGroup) return
        lateinit var dialog: AlertDialog
        val (nameFieldView, nameInput) = buildDialogField(
            eyebrow = "SUB-GROUP NAME",
            iconPath = ICON_LEDGER,
            hintText = "e.g. Group 2, Rao Household",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            addView(label("Add sub-group", 20f, ink, true).apply { letterSpacing = -0.02f })
            addView(
                label("Group members together to track shared balances cleanly.", 12.5f, muted, false),
                margins(top = 4, bottom = 18)
            )
            addView(nameFieldView, margins(bottom = 20))
        }
        val (actionsRow, addBtn) = buildDialogActions(
            primaryText = "Add",
            onCancel = { dialog.dismiss() }
        )
        container.addView(actionsRow, matchWrap())

        dialog = AlertDialog.Builder(this).setView(container).create()
        addBtn.setOnClickListener {
            val famName = nameInput.text.toString().trim()
            val exists = families.any { it.name.trim().equals(famName, ignoreCase = true) }
            when {
                famName.isBlank() -> {
                    nameInput.error = "Enter a name"
                    nameInput.requestFocus()
                }
                famName.length > 60 -> nameInput.error = "Must be 60 characters or fewer"
                exists -> nameInput.error = "That sub-group already exists"
                else -> {
                    addBtn.isEnabled = false
                    addBtn.alpha = 0.65f
                    addBtn.text = "Adding…"
                    repository.addFamily(groupId, famName) { result ->
                        if (isFinishing || isDestroyed) return@addFamily
                        result.onSuccess {
                            dialog.dismiss()
                            loadGroupDetails(false)
                            Toast.makeText(this, "$famName added", Toast.LENGTH_SHORT).show()
                        }.onFailure { error ->
                            addBtn.isEnabled = true
                            addBtn.alpha = 1f
                            addBtn.text = "Add"
                            Log.w("GroupExpenses", "Could not add family", error)
                            Toast.makeText(this, "Couldn't add sub-group.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
        dialog.show()
    }

    private fun showEditFamilyDialog(
        family: GroupFamily?,
        currentName: String,
        familyMembers: List<GroupMember>
    ) {
        if (isPersonalGroup || !canDeleteGroup) return
        lateinit var dialog: AlertDialog
        val (nameFieldView, nameInput) = buildDialogField(
            eyebrow = "SUB-GROUP NAME",
            iconPath = ICON_LEDGER,
            hintText = "Sub-group name",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            initialText = currentName
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            addView(label("Edit sub-group", 20f, ink, true).apply { letterSpacing = -0.02f })
            addView(
                label("Rename this sub-group across expenses and balances.", 12.5f, muted, false),
                margins(top = 4, bottom = 18)
            )
            addView(nameFieldView, margins(bottom = 20))
        }
        val canDeleteEmpty = family != null && familyMembers.isEmpty()
        val (actionsRow, saveBtn) = buildDialogActions(
            primaryText = "Save",
            onCancel = { dialog.dismiss() },
            neutralText = if (canDeleteEmpty) "Delete" else null,
            onNeutral = if (canDeleteEmpty && family != null) {
                {
                    dialog.dismiss()
                    repository.deleteFamily(groupId, family.id) { result ->
                        if (isFinishing || isDestroyed) return@deleteFamily
                        result.onSuccess {
                            loadGroupDetails(false)
                            Toast.makeText(this, "${family.name} deleted", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            Toast.makeText(this, "Couldn't delete sub-group.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } else null
        )
        container.addView(actionsRow, matchWrap())

        dialog = AlertDialog.Builder(this).setView(container).create()
        saveBtn.setOnClickListener {
            val newName = nameInput.text.toString().trim()
            val exists = families.any { it.id != family?.id && it.name.trim().equals(newName, ignoreCase = true) }
            when {
                newName.isBlank() -> {
                    nameInput.error = "Enter a name"
                    nameInput.requestFocus()
                }
                newName.length > 60 -> nameInput.error = "Must be 60 characters or fewer"
                exists -> nameInput.error = "That sub-group already exists"
                else -> {
                    saveBtn.isEnabled = false
                    saveBtn.alpha = 0.65f
                    saveBtn.text = "Saving…"
                    val onDone: (Result<Unit>) -> Unit = { result ->
                        if (!isFinishing && !isDestroyed) {
                            result.onSuccess {
                                dialog.dismiss()
                                loadGroupDetails(false)
                                Toast.makeText(this, "Sub-group updated", Toast.LENGTH_SHORT).show()
                            }.onFailure { error ->
                                saveBtn.isEnabled = true
                                saveBtn.alpha = 1f
                                saveBtn.text = "Save"
                                Log.w("GroupExpenses", "Could not update family", error)
                                Toast.makeText(this, "Couldn't update sub-group.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    if (family != null) {
                        repository.updateFamily(groupId, family, newName, familyMembers, onDone)
                    } else {
                        repository.createFamilyAndAssignMembers(groupId, newName, familyMembers) { res ->
                            onDone(res.map { })
                        }
                    }
                }
            }
        }
        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
        dialog.show()
    }

    private fun showAddMemberDialog(
        preselectedFamilyId: String? = null,
        preselectedFamilyName: String? = null
    ) {
        if (isPersonalGroup) return
        lateinit var dialog: AlertDialog
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true

        val (nameFieldView, nameInput) = buildDialogField(
            eyebrow = "NAME",
            iconPath = ICON_PERSON,
            hintText = "Full name or nickname",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        val (phoneFieldView, phoneInput) = buildDialogField(
            eyebrow = "PHONE · OPTIONAL",
            iconPath = ICON_PHONE,
            hintText = "Phone number",
            inputTypeValue = InputType.TYPE_CLASS_PHONE
        )
        val (emailFieldView, emailInput) = buildDialogField(
            eyebrow = "EMAIL · OPTIONAL",
            iconPath = ICON_MAIL,
            hintText = "Email for invite & syncing",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
        val (includeCard, isIncludeChecked) = buildToggleCard(
            title = "Include in split calculations",
            subtitle = "Turn off for dependents who shouldn't owe a share.",
            initialChecked = true
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            val titleRow = LinearLayout(this@GroupExpensesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(
                label(if (!preselectedFamilyName.isNullOrBlank()) "Add member" else "Add person", 20f, ink, true).apply {
                    letterSpacing = -0.02f
                    maxLines = 1
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )
            if (!preselectedFamilyName.isNullOrBlank()) {
                val badge = LinearLayout(this@GroupExpensesActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(9), dp(4), dp(11), dp(4))
                    background = rounded(themePalette.primaryLight, 12)
                    addView(
                        ImageView(this@GroupExpensesActivity).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_LEDGER, accent))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(5) }
                    )
                    addView(
                        label(preselectedFamilyName, 11.5f, accent, true).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            maxWidth = dp(130)
                        }
                    )
                }
                titleRow.addView(badge)
            }
            addView(titleRow, matchWrap())
            addView(
                label("Add someone to split and track expenses with.", 12.5f, muted, false),
                margins(top = 4, bottom = 16)
            )
            addView(nameFieldView, margins(bottom = 12))
            addView(phoneFieldView, margins(bottom = 12))
            addView(emailFieldView, margins(bottom = 14))
            addView(includeCard, margins(bottom = 20))
        }
        val (actionsRow, addButton) = buildDialogActions(
            primaryText = if (!preselectedFamilyName.isNullOrBlank()) "Add member" else "Add person",
            onCancel = { dialog.dismiss() }
        )
        container.addView(actionsRow, matchWrap())

        dialog = AlertDialog.Builder(this).setView(container).create()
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
            val emailOnGroup = email.isNotBlank() && (
                currentGroup?.memberEmails?.any { it.trim().equals(normalizedEmail, ignoreCase = true) } == true ||
                    currentGroup?.pendingInviteEmails?.any { it.trim().equals(normalizedEmail, ignoreCase = true) } == true
                )

            when {
                name.isBlank() -> {
                    nameInput.error = "Enter a name"
                    nameInput.requestFocus()
                }
                name.length > 80 -> nameInput.error = "Name must be 80 characters or fewer"
                nameExists -> nameInput.error = "That name is already in this group"
                phone.length > 24 -> phoneInput.error = "Phone number must be 24 characters or fewer"
                phoneExists -> phoneInput.error = "This phone number is already in the group"
                email.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                    emailInput.error = "Enter a valid email address"
                existingMemberByEmail != null || isOwnEmail || emailOnGroup ->
                    emailInput.error = "This user is already in the group"
                else -> {
                    val originalText = addButton.text
                    addButton.isEnabled = false
                    addButton.alpha = 0.65f
                    addButton.text = "Adding…"
                    repository.addMember(
                        groupId = groupId,
                        fullName = name,
                        email = email.ifBlank { null },
                        phone = phone.ifBlank { null },
                        familyId = preselectedFamilyId,
                        family = preselectedFamilyName,
                        splitRatio = 1.0,
                        includeInFamilySplit = isIncludeChecked()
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
                            addButton.alpha = 1f
                            addButton.text = originalText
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
        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        nameInput.post {
            nameInput.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(nameInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun showEditMemberDialog(member: GroupMember) {
        if (isPersonalGroup || !canDeleteGroup) return
        lateinit var dialog: AlertDialog
        val isSelf = ExpenseRowUi.isCurrentUser(currentGroup, member)
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true

        val (nameFieldView, nameInput) = buildDialogField(
            eyebrow = "NAME",
            iconPath = ICON_PERSON,
            hintText = "Full name or nickname",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            initialText = member.name
        )
        val (phoneFieldView, phoneInput) = buildDialogField(
            eyebrow = "PHONE · OPTIONAL",
            iconPath = ICON_PHONE,
            hintText = "Phone number",
            inputTypeValue = InputType.TYPE_CLASS_PHONE,
            initialText = member.phone
        )
        val (emailFieldView, emailInput) = buildDialogField(
            eyebrow = "EMAIL · OPTIONAL",
            iconPath = ICON_MAIL,
            hintText = "Email for invite & syncing",
            inputTypeValue = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            initialText = member.email
        )
        val (includeCard, isIncludeChecked) = buildToggleCard(
            title = "Include in split calculations",
            subtitle = "Turn off for dependents who shouldn't owe a share.",
            initialChecked = member.includeInFamilySplit
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
            val titleRow = LinearLayout(this@GroupExpensesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(
                label(if (isSelf) "Edit my name" else "Edit person", 20f, ink, true).apply {
                    letterSpacing = -0.02f
                    maxLines = 1
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )
            if (isMultiFamilyGroup && !member.family.isNullOrBlank()) {
                val badge = LinearLayout(this@GroupExpensesActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(9), dp(4), dp(11), dp(4))
                    background = rounded(themePalette.primaryLight, 12)
                    addView(
                        ImageView(this@GroupExpensesActivity).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_LEDGER, accent))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        },
                        LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(5) }
                    )
                    addView(
                        label(member.family, 11.5f, accent, true).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            maxWidth = dp(130)
                        }
                    )
                }
                titleRow.addView(badge)
            }
            addView(titleRow, matchWrap())
            addView(
                label(
                    if (isSelf) "Update your display name inside this group."
                    else "Update contact details or split settings.",
                    12.5f, muted, false
                ),
                margins(top = 4, bottom = 14)
            )
            val memberEmailLower = member.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val isInviteDeclined = !isSelf &&
                member.userUid == null &&
                memberEmailLower.isNotBlank() &&
                currentGroup?.declinedInviteEmails?.contains(memberEmailLower) == true
            if (isInviteDeclined) {
                val declinedBanner = LinearLayout(this@GroupExpensesActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(10), dp(10))
                    background = rounded(oweBg, 13, oweBorder)
                    val textCol = LinearLayout(this@GroupExpensesActivity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    textCol.addView(label("Invitation declined", 12.5f, oweRed, true))
                    textCol.addView(
                        label("Send another invite to $memberEmailLower", 11f, muted, false).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                    addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(10)
                    })
                    val reinviteBtn = TextView(this@GroupExpensesActivity).apply {
                        text = "Re-invite"
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        val reinviteBg = if (themePalette.isDark) Color.rgb(168, 52, 60) else Color.rgb(176, 49, 57)
                        background = rippleRounded(reinviteBg, 11, null, Color.argb(55, 255, 255, 255))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            isEnabled = false
                            alpha = 0.65f
                            text = "Sending…"
                            repository.resendInvitation(
                                groupId = groupId,
                                userEmail = memberEmailLower,
                                ownerEmail = FirebaseAuth.getInstance().currentUser?.email,
                                memberCount = members.size
                            ) { res ->
                                if (isFinishing || isDestroyed) return@resendInvitation
                                res.onSuccess {
                                    dialog.dismiss()
                                    loadGroupDetails(false)
                                    sendInviteEmailAfterAdd(memberEmailLower, member.name)
                                }.onFailure { err ->
                                    isEnabled = true
                                    alpha = 1f
                                    text = "Re-invite"
                                    Log.w("GroupExpenses", "Re-invite failed", err)
                                    Toast.makeText(
                                        this@GroupExpensesActivity,
                                        "Couldn't re-send invitation.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    }
                    addView(reinviteBtn)
                }
                addView(declinedBanner, margins(bottom = 14))
            } else if (!isSelf &&
                member.userUid == null &&
                memberEmailLower.isNotBlank() &&
                currentGroup?.pendingInviteEmails?.contains(memberEmailLower) == true
            ) {
                val pendingBanner = LinearLayout(this@GroupExpensesActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(10), dp(10))
                    background = rounded(themePalette.amberBg, 13, themePalette.amberBorder)
                    val textCol = LinearLayout(this@GroupExpensesActivity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    textCol.addView(label("Invitation pending", 12.5f, themePalette.amberText, true))
                    textCol.addView(
                        label("Waiting for approval from $memberEmailLower", 11f, muted, false).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                    addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(10)
                    })
                    val notifyBtn = TextView(this@GroupExpensesActivity).apply {
                        text = "Notify"
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        setPadding(dp(14), dp(8), dp(14), dp(8))
                        val notifyBg = if (themePalette.isDark) Color.rgb(184, 124, 24) else Color.rgb(178, 112, 18)
                        background = rippleRounded(notifyBg, 11, null, Color.argb(55, 255, 255, 255))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            dialog.dismiss()
                            sendInviteEmailAfterAdd(memberEmailLower, member.name)
                        }
                    }
                    addView(notifyBtn)
                }
                addView(pendingBanner, margins(bottom = 14))
            }
            addView(nameFieldView, margins(bottom = 12))
            if (!isSelf) {
                addView(phoneFieldView, margins(bottom = 12))
                addView(emailFieldView, margins(bottom = 14))
            }
            addView(includeCard, margins(bottom = 20))
        }
        val (actionsRow, saveButton) = buildDialogActions(
            primaryText = "Save",
            onCancel = { dialog.dismiss() }
        )
        container.addView(actionsRow, matchWrap())

        dialog = AlertDialog.Builder(this).setView(container).create()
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
                newName.isBlank() -> {
                    nameInput.error = "Enter a name"
                    nameInput.requestFocus()
                }
                newName.length > 80 -> nameInput.error = "Name must be 80 characters or fewer"
                nameExists -> nameInput.error = "That name is already in this group"
                !isSelf && newPhone.length > 24 -> phoneInput.error = "Phone number must be 24 characters or fewer"
                phoneExists -> phoneInput.error = "This phone number is already in the group"
                !isSelf && newEmail.isNotBlank() && !Patterns.EMAIL_ADDRESS.matcher(newEmail).matches() ->
                    emailInput.error = "Enter a valid email address"
                emailExists -> emailInput.error = "This email is already in the group"
                else -> {
                    saveButton.isEnabled = false
                    saveButton.alpha = 0.65f
                    saveButton.text = "Saving…"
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
                        newIncludeInFamilySplit = isIncludeChecked()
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
                            saveButton.alpha = 1f
                            saveButton.text = "Save"
                            Log.w("GroupExpenses", "Could not update member", error)
                            Toast.makeText(this, "Couldn't update this person.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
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
        lateinit var dialog: AlertDialog
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(18))
            background = rounded(surface, 22, line)
            addView(
                label("$nickname added", 19f, ink, true),
                margins(bottom = 8)
            )
            if (!fallbackReason.isNullOrBlank()) {
                addView(
                    LinearLayout(this@GroupExpensesActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(9), dp(12), dp(9))
                        background = rounded(themePalette.amberBg, 12, themePalette.amberBorder)
                        addView(label(fallbackReason, 12f, themePalette.amberText, false))
                    },
                    margins(bottom = 12)
                )
            }
            addView(
                label(
                    "$nickname will get an invitation to join $groupName once they sign in with $email. Send them an invite?",
                    13.5f,
                    muted,
                    false
                ).apply { setLineSpacing(dp(2).toFloat(), 1f) },
                margins(bottom = 18)
            )
            addView(
                TextView(this@GroupExpensesActivity).apply {
                    text = "Send email"
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    background = rippleRounded(green, 14, null, Color.argb(55, 255, 255, 255))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialog.dismiss()
                        openInviteEmailComposer(email, nickname)
                    }
                },
                margins(bottom = 8)
            )
            val secondaryRow = LinearLayout(this@GroupExpensesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    TextView(this@GroupExpensesActivity).apply {
                        text = "Share"
                        textSize = 13.5f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(accent)
                        gravity = Gravity.CENTER
                        setPadding(dp(14), dp(11), dp(14), dp(11))
                        background = rippleRounded(themePalette.primaryLight, 14, themePalette.primaryBorder, primaryRipple(28))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            dialog.dismiss()
                            shareInviteText(email, nickname)
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(8)
                    }
                )
                addView(
                    TextView(this@GroupExpensesActivity).apply {
                        text = "Done"
                        textSize = 13.5f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(ink)
                        gravity = Gravity.CENTER
                        setPadding(dp(14), dp(11), dp(14), dp(11))
                        background = rippleRounded(themePalette.surfaceMuted, 14, line, primaryRipple(20))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { dialog.dismiss() }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
            addView(secondaryRow)
        }
        val outer = FrameLayout(this).apply {
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(
                card,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        dialog = AlertDialog.Builder(this)
            .setView(outer)
            .create()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.show()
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

    private fun openAddSettlementScreen() {
        val totalParticipants = members.size + families.count { fam ->
            members.none { it.familyId == fam.id }
        }
        if (totalParticipants < 2) {
            Toast.makeText(this, "Add at least 2 members to record a settlement.", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(this, SettleUpActivity::class.java)
                .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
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
            activeFilter.mode != ExpenseDateFilter.Mode.THIS_MONTH &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(expenses, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
        }
        val scopedExpenses = ExpenseDateFilter.filterExpenses(expenses, activeFilter)
        val nonSettlementExpenses = scopedExpenses.filter { !it.isSettlement }
        val totalAmount = nonSettlementExpenses.sumOf { it.amount }
        val txCount = nonSettlementExpenses.size
        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true

        summaryText.text = formatRupeeCompact(totalAmount)
        summaryPeriod.text = activeFilter.displayLabel()
        heroStatCountValue.text = txCount.toString()
        heroStatPeopleLabel.text = if (isMultiFamilyGroup) "SUB-GROUPS" else "PEOPLE"
        heroStatPeopleValue.text = if (isMultiFamilyGroup) {
            MultiFamilyHelper.buildFamilyBuckets(families, loadedMembers, includeEmptyFamilies = true).size.toString()
        } else {
            loadedMembers.size.toString()
        }
        heroStatAvgValue.text = if (txCount > 0) formatRupeeCompact(totalAmount / txCount) else "₹0"
        filterBar.render(activeFilter, expenses)

        renderMembers(loadedMembers, scopedExpenses)

        categoryBreakdown.removeAllViews()
        val totals = nonSettlementExpenses.groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.amount } }
            .toList()
            .sortedByDescending { it.second }
        if (totals.isEmpty()) {
            categoryBreakdown.addView(label("No spending recorded for this period yet.", 13f, subtle, false))
        } else {
            val safeTotal = totalAmount.coerceAtLeast(1.0)
            totals.forEachIndexed { index, (category, amount) ->
                val share = (amount / safeTotal).coerceIn(0.0, 1.0)
                val pct = (share * 100.0).roundToInt()
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(
                    label(category, 13.5f, ink, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                top.addView(
                    label("$pct%", 11.5f, subtle, true).apply {
                        setPadding(0, 0, dp(8), 0)
                    }
                )
                top.addView(label(formatRupeeCompact(amount), 13.5f, ink, true))
                item.addView(top)

                val track = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = rounded(themePalette.surfaceMuted, 4)
                    clipToOutline = true
                }
                val filledWeight = share.toFloat().coerceAtLeast(0.03f)
                val emptyWeight = (1f - filledWeight).coerceAtLeast(0f)
                track.addView(
                    View(this).apply {
                        background = rounded(if (index == 0) accent else themePalette.sharedBar, 4)
                    },
                    LinearLayout.LayoutParams(0, dp(7), filledWeight)
                )
                if (emptyWeight > 0.001f) {
                    track.addView(
                        View(this),
                        LinearLayout.LayoutParams(0, dp(7), emptyWeight)
                    )
                }
                item.addView(track, margins(top = 7))
                categoryBreakdown.addView(item, margins(bottom = if (index == totals.lastIndex) 0 else 13))
            }
        }

        expenseList.removeAllViews()
        val displayItems = ExpenseRowUi.groupExpensesForDisplay(scopedExpenses)
        expensesCountBadge.text = displayItems.size.toString()
        expensesSeeAllPill.visibility = if (displayItems.size > 3) View.VISIBLE else View.GONE

        if (scopedExpenses.isEmpty()) {
            val empty = card().apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(28), dp(24), dp(26))
                addView(
                    ImageView(this@GroupExpensesActivity).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_WALLET, accent))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(13), dp(13), dp(13), dp(13))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(themePalette.primaryLight)
                        }
                    },
                    LinearLayout.LayoutParams(dp(50), dp(50))
                )
                addView(label("No expenses yet", 16f, ink, true), margins(top = 12))
                addView(
                    label(
                        if (activeFilter.mode == ExpenseDateFilter.Mode.ALL_TIME)
                            "Tap + Add expense to record your first expense."
                        else
                            "No expenses recorded for ${activeFilter.displayLabel()}.",
                        12.5f, muted, false
                    ).apply { gravity = Gravity.CENTER },
                    margins(top = 4)
                )
            }
            expenseList.addView(empty, matchWrap())
        } else {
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
                expenseList.addView(row, margins(bottom = 10))
            }
            if (displayItems.size > 3) {
                val seeMoreButton = TextView(this).apply {
                    text = "View all ${displayItems.size} expenses"
                    textSize = 13.5f
                    setTextColor(accent)
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    background = rippleRounded(surface, 16, line, primaryRipple(20))
                    elevation = dp(1).toFloat()
                    setPadding(dp(14), dp(13), dp(14), dp(13))
                    isClickable = true
                    isFocusable = true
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
        background = rounded(surface, 20, line)
        elevation = dp(1).toFloat()
    }

    private fun input(hintText: String, inputTypeValue: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeValue
        isSingleLine = true
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(subtle)
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = rounded(themePalette.canvas, 14, line)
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

    private fun roundedStroke(color: Int, radiusDp: Int, stroke: Int, strokeDp: Float) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dpFloat(strokeDp), stroke)
        }

    private fun rippleRounded(
        color: Int,
        radiusDp: Int,
        stroke: Int?,
        rippleColor: Int
    ): Drawable {
        val content = rounded(color, radiusDp, stroke)
        val mask = rounded(Color.WHITE, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    private fun rippleOval(
        color: Int,
        stroke: Int?,
        rippleColor: Int
    ): Drawable {
        val content = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            stroke?.let { setStroke(dp(1), it) }
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    private fun formatRupee(amount: Double, allowDecimals: Boolean): String {
        val formatter = NumberFormat.getNumberInstance(indianLocale).apply {
            minimumFractionDigits = if (allowDecimals) 2 else 0
            maximumFractionDigits = if (allowDecimals) 2 else 0
        }
        return "₹${formatter.format(amount)}"
    }

    private fun formatRupeeCompact(amount: Double): String {
        val absAmount = abs(amount)
        val hasPaise = absAmount > 0.0 && absAmount < 1000.0 && (absAmount % 1.0) > 0.005
        return formatRupee(amount, allowDecimals = hasPaise)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dpFloat(value: Float): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }

    /** Custom diagonal gradient hero card background with subtle translucent geometric arcs. */
    private class HeroCardDrawable(
        private val startColor: Int,
        private val endColor: Int,
        private val cornerRadiusPx: Float
    ) : Drawable() {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(18, 255, 255, 255)
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(22, 255, 255, 255)
        }
        private val clipPath = android.graphics.Path()
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            rect.set(b)
            bgPaint.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                startColor, endColor, Shader.TileMode.CLAMP
            )
            clipPath.reset()
            clipPath.addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, android.graphics.Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(rect, bgPaint)
            val w = rect.width()
            val h = rect.height()
            canvas.drawCircle(rect.right - w * 0.08f, rect.top + h * 0.12f, h * 0.62f, glowPaint)
            canvas.drawCircle(rect.left + w * 0.06f, rect.bottom + h * 0.22f, h * 0.52f, glowPaint)
            canvas.drawCircle(rect.right - w * 0.08f, rect.top + h * 0.12f, h * 0.78f, ringPaint)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.OPAQUE"))
        override fun getOpacity(): Int = PixelFormat.OPAQUE

        override fun getOutline(outline: android.graphics.Outline) {
            if (!bounds.isEmpty) {
                outline.setRoundRect(bounds, cornerRadiusPx)
            }
        }
    }
}
