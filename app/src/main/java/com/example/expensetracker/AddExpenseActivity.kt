package com.example.expensetracker

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.app.AlertDialog
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

class AddExpenseActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
        const val EXTRA_EXPENSE_ID = "expense_id"
        const val EXTRA_SPLIT_ID = "expense_split_id"
        private const val MATCH_TOLERANCE = 0.009
        private const val PERCENT_TOLERANCE = 0.01
    }

    private enum class EntryType { INDIVIDUAL, SHARED, SPLIT }
    private enum class SharedInputMode { AMOUNT, PERCENT }
    private enum class PayerInputMode { BY_FAMILY, BY_MEMBER }
    private enum class SplitInputMode { EQUAL_FAMILY, EQUAL_PERSON, AMOUNT, PERCENT }
    private enum class SplitSelectionTab { EQUAL_FAMILY, EQUAL_PERSON, UNEQUAL }

    private var groupId: String = ""
    private var groupName: String = ""
    private var editingExpenseId: String? = null
    private var editingSplitId: String? = null
    private var editingExpense: Expense? = null
    private var existingSharedItems: List<Expense> = emptyList()
    private var currentGroup: ExpenseGroup? = null
    private var availableFamilies: List<GroupFamily> = emptyList()
    private var familyBuckets: List<MultiFamilyHelper.FamilyBucket> = emptyList()
    private var availableMembers: List<GroupMember> = emptyList()
    private var selectedDateTime: Calendar = ExpenseDateTime.now()
    private var initialRawDate: String? = null
    private var dateTimeEdited = false
    private var selectedCategory: String? = null
    private var selectedSubcategory: String? = null
    private var selectedPaymentMethod: String? = null
    private lateinit var customPaymentMethodInput: EditText
    private var selectedType: EntryType = EntryType.INDIVIDUAL
    private var sharedMode: SharedInputMode = SharedInputMode.AMOUNT
    private var payerMode: PayerInputMode = PayerInputMode.BY_MEMBER
    private var splitMode: SplitInputMode = SplitInputMode.EQUAL_PERSON
    private var lastUnequalMode: SplitInputMode = SplitInputMode.AMOUNT
    private var suppressWatcher = false
    private var payersManuallyEdited = false

    // Shared (multi-payer) inputs
    private val sharedContributionInputs = linkedMapOf<String, EditText>()
    private val sharedCalcLabels = linkedMapOf<String, TextView>()

    // Split (one or more payers, split shares show who owes what) inputs
    private val visiblePayerIds = linkedSetOf<String>()
    private val splitPayerRows = linkedMapOf<String, LinearLayout>()
    private val splitPayerInputs = linkedMapOf<String, EditText>()
    private val splitPayerRemoveBtns = linkedMapOf<String, ImageView>()

    private val visibleFamilyPayerKeys = linkedSetOf<String>()
    private val splitFamilyPayerRows = linkedMapOf<String, LinearLayout>()
    private val splitFamilyPayerInputs = linkedMapOf<String, EditText>()
    private val splitFamilyPayerRemoveBtns = linkedMapOf<String, ImageView>()
    private val splitFamilyPayerCalcLabels = linkedMapOf<String, TextView>()
    private var onLedgerPayerSummaryChanged: (() -> Unit)? = null

    private val splitMemberChecks = linkedMapOf<String, CheckBox>()
    private val splitShareInputs = linkedMapOf<String, EditText>()
    private val splitCalcLabels = linkedMapOf<String, TextView>()
    private val splitFamilyChecks = linkedMapOf<String, CheckBox>()
    private val splitFamilyRatioInputs = linkedMapOf<String, EditText>()
    private val splitFamilyCalcLabels = linkedMapOf<String, TextView>()
    private val splitCardUpdaters = linkedMapOf<String, () -> Unit>()
    private val splitSelectionByTab = mutableMapOf<SplitSelectionTab, MutableSet<String>>()
    private val splitFamilySelectionByTab = mutableMapOf<SplitSelectionTab, MutableSet<String>>()

    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var titleText: TextView
    private lateinit var cardTitleText: TextView
    private lateinit var cardSubtitleText: TextView
    private lateinit var amountLabelText: TextView
    private lateinit var amountInput: EditText
    private lateinit var categoryFieldBox: LinearLayout
    private lateinit var categoryFieldText: TextView
    private lateinit var subcategoryCol: LinearLayout
    private lateinit var subcategoryFieldBox: LinearLayout
    private lateinit var subcategoryFieldIcon: ImageView
    private lateinit var subcategoryFieldText: TextView
    private lateinit var noteCol: LinearLayout
    private lateinit var noteLabelText: TextView
    private lateinit var switchToSubcategoryLink: TextView
    private lateinit var noteInput: EditText
    private lateinit var typeToggleContainer: LinearLayout
    private lateinit var individualTypeTab: TextView
    private lateinit var sharedTypeTab: TextView
    private lateinit var splitTypeTab: TextView
    private lateinit var payerSection: LinearLayout
    private lateinit var payerLabelText: TextView
    private lateinit var payerInput: Spinner

    private lateinit var sharedCard: LinearLayout
    private lateinit var sharedTotalText: TextView
    private lateinit var sharedModeHintText: TextView
    private lateinit var sharedAmountModeBtn: TextView
    private lateinit var sharedPercentModeBtn: TextView
    private lateinit var sharedStatusText: TextView

    private lateinit var splitPayersCard: LinearLayout
    private lateinit var splitPayersTotalText: TextView
    private lateinit var splitPayersAddBtn: ImageView
    private lateinit var splitPayersHintText: TextView
    private lateinit var splitPayersStatusText: TextView
    private var payerByFamilyModeBtn: TextView? = null
    private var payerByMemberModeBtn: TextView? = null

    private lateinit var splitCard: LinearLayout
    private lateinit var splitTotalText: TextView
    private lateinit var splitModeHintText: TextView
    private var splitEqualFamilyModeBtn: TextView? = null
    private lateinit var splitEqualPersonModeBtn: TextView
    private lateinit var splitUnequalModeBtn: TextView
    private lateinit var splitUnequalSubToggle: LinearLayout
    private lateinit var splitAmountModeBtn: TextView
    private lateinit var splitPercentModeBtn: TextView
    private lateinit var splitStatusText: TextView

    private lateinit var saveButton: Button

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val red get() = themePalette.dangerText
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line

    private val isEditSharedMode: Boolean get() = !editingSplitId.isNullOrBlank()
    private val isEditSingleMode: Boolean get() = !editingExpenseId.isNullOrBlank()
    private val isEditMode: Boolean get() = isEditSharedMode || isEditSingleMode

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        editingExpenseId = intent.getStringExtra(EXTRA_EXPENSE_ID)?.takeIf { it.isNotBlank() }
        editingSplitId = intent.getStringExtra(EXTRA_SPLIT_ID)?.takeIf { it.isNotBlank() }
        if (groupId.isBlank()) {
            finish()
            return
        }
        AppTheme.applySystemBars(this, themePalette)
        showLoadingScreen()
        loadGroupMembers()
    }

    override fun onResume() {
        super.onResume()
        requireVerifiedSession()
        if (::themePalette.isInitialized) AppTheme.syncOrRecreate(this, themePalette.signature)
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

    private fun loadGroupMembers() {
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
                availableFamilies = details.families

                if (isEditSharedMode) {
                    if (details.group.isPersonal) {
                        finish()
                        return@onSuccess
                    }
                    val matching = details.expenses.filter { it.splitId == editingSplitId }
                    if (matching.isEmpty()) {
                        Toast.makeText(this, "This shared expense no longer exists.", Toast.LENGTH_SHORT).show()
                        finish()
                        return@onSuccess
                    }
                    existingSharedItems = matching
                    availableMembers = details.members
                    selectedType = EntryType.SPLIT
                } else if (isEditSingleMode) {
                    val found = details.expenses.firstOrNull { it.id == editingExpenseId }
                    if (found == null) {
                        Toast.makeText(this, "This expense no longer exists.", Toast.LENGTH_SHORT).show()
                        finish()
                        return@onSuccess
                    }
                    editingExpense = found
                    availableMembers = details.members
                    val hasMultipleFamilies = details.group.isMultiFamily && details.families.size > 1
                    selectedType = if (details.group.isPersonal || (details.members.size <= 1 && !hasMultipleFamilies)) {
                        EntryType.INDIVIDUAL
                    } else {
                        EntryType.SPLIT
                    }
                    if (selectedType == EntryType.SPLIT && found.splitShares.isNotEmpty()) {
                        splitMode = SplitInputMode.AMOUNT
                    }
                } else {
                    availableMembers = details.members
                    val hasMultipleFamilies = details.group.isMultiFamily && details.families.size > 1
                    selectedType = if (details.group.isPersonal || (details.members.size <= 1 && !hasMultipleFamilies)) {
                        EntryType.INDIVIDUAL
                    } else {
                        EntryType.SPLIT
                    }
                    splitMode = SplitInputMode.EQUAL_PERSON
                }
                familyBuckets = if (details.group.isMultiFamily) {
                    ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(
                        details.group,
                        MultiFamilyHelper.buildFamilyBuckets(availableFamilies, availableMembers, includeEmptyFamilies = true)
                    )
                } else {
                    emptyList()
                }
                payerMode = PayerInputMode.BY_MEMBER

                if (availableMembers.isEmpty()) {
                    Toast.makeText(this, "Add a person to this group first.", Toast.LENGTH_LONG).show()
                    finish()
                    return@onSuccess
                }
                createScreen()
                updateTypeUi()
                updateSharedModeUi()
                updatePayerModeUi()
                updateSplitModeUi()
                updateSummaries()
            }.onFailure { error ->
                Log.w("AddExpenseActivity", "Could not load group details", error)
                Toast.makeText(
                    this,
                    error.localizedMessage ?: "Couldn't load group details.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }
    }

    private fun createScreen() {
        val existingSingle = editingExpense
        val firstShared = existingSharedItems.firstOrNull()
        val initialRef = existingSingle ?: firstShared
        val existingSharedByMember = existingSharedItems
            .groupBy { it.paidByMemberId }
            .mapValues { it.value.sumOf { exp -> exp.amount } }
        val existingSplitSharesByMember = existingSingle?.splitShares
            ?.groupBy { it.memberId }
            ?.mapValues { it.value.sumOf { share -> share.amount } }
            .orEmpty()
        val existingSplitPayersByMember = when {
            isEditSharedMode -> existingSharedByMember
            existingSingle != null -> existingSingle.resolvedPayers
                .groupBy { it.memberId }
                .mapValues { it.value.sumOf { payer -> payer.amount } }
            else -> emptyMap()
        }
        val initialTotal = when {
            isEditSharedMode -> existingSharedItems.sumOf { it.amount }
            existingSingle != null -> existingSingle.amount
            else -> 0.0
        }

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
            setPadding(dp(20), dp(8), dp(20), dp(48))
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
                dp(36) + insets.bottom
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
        titleText = label(if (isEditMode) "Edit Expense" else "Add Expense", 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleStack.addView(titleText)
        if (groupName.isNotBlank()) {
            titleStack.addView(label(groupName, 12f, muted, false).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(1), 0, 0)
            })
        }
        topRow.addView(
            titleStack,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        )
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (
                    !suppressWatcher &&
                    ::sharedStatusText.isInitialized &&
                    ::splitPayersStatusText.isInitialized &&
                    ::splitStatusText.isInitialized
                ) {
                    updateSummaries()
                }
            }
        }

        val formCard = card()
        cardTitleText = label("Expense details", 19f, ink, true)
        formCard.addView(cardTitleText)
        cardSubtitleText = label("Keep track of the little things.", 13f, muted, false).apply {
            setPadding(0, dp(3), 0, dp(16))
        }
        formCard.addView(cardSubtitleText)

        val existingPaymentMethod = initialRef?.paymentMethod?.trim()?.takeIf { it.isNotBlank() }
        val knownPaymentMethods = SettleUpActivity.PAYMENT_METHODS
        val preselectedCustomMethod = if (existingPaymentMethod != null && knownPaymentMethods.none { it.equals(existingPaymentMethod, ignoreCase = true) }) {
            selectedPaymentMethod = "Other"
            existingPaymentMethod
        } else {
            selectedPaymentMethod = knownPaymentMethods.firstOrNull { it.equals(existingPaymentMethod, ignoreCase = true) }
            null
        }
        customPaymentMethodInput = input(
            "Enter payment method (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        ).apply {
            visibility = if (selectedPaymentMethod == "Other") View.VISIBLE else View.GONE
            preselectedCustomMethod?.let { setText(it) }
        }

        val paymentIconRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        val paymentScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(paymentIconRow)
        }
        val paymentDividerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val paymentLeftLine = View(this).apply { setBackgroundColor(line) }
        val paymentRightLine = View(this).apply { setBackgroundColor(line) }
        val selectedPaymentLabel = label("", 11f, accent, true).apply {
            setPadding(dp(10), dp(2), dp(10), dp(2))
            background = rounded(themePalette.primaryLight, 10, themePalette.primaryBorder)
            visibility = View.GONE
        }
        val paymentBadgeViews = mutableListOf<Pair<String, FrameLayout>>()
        val selectedStrokePx = (2f * resources.displayMetrics.density).toInt().coerceAtLeast(2)
        val unselectedStrokePx = dp(1)

        fun refreshPaymentStrip() {
            val current = selectedPaymentMethod
            paymentBadgeViews.forEach { (method, badge) ->
                val isSelected = method == current
                badge.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (isSelected) themePalette.primaryLight else themePalette.surface)
                    setStroke(
                        if (isSelected) selectedStrokePx else unselectedStrokePx,
                        if (isSelected) accent else line
                    )
                }
                badge.alpha = if (current == null || isSelected) 1f else 0.72f
                badge.isSelected = isSelected
            }
            if (current != null) {
                selectedPaymentLabel.text = current
                selectedPaymentLabel.visibility = View.VISIBLE
            } else {
                selectedPaymentLabel.visibility = View.GONE
            }
            customPaymentMethodInput.visibility = if (current == "Other") View.VISIBLE else View.GONE
        }

        fun scrollToPaymentBadge(method: String?, smooth: Boolean = true) {
            if (method == null) return
            val badge = paymentBadgeViews.firstOrNull { it.first == method }?.second ?: return
            val viewWidth = paymentScroll.width
            val contentWidth = paymentIconRow.width
            if (viewWidth <= 0 || contentWidth <= 0) return
            val maxScroll = (contentWidth - viewWidth).coerceAtLeast(0)
            val targetX = (badge.left + badge.width / 2 - viewWidth / 2).coerceIn(0, maxScroll)
            if (smooth) {
                paymentScroll.smoothScrollTo(targetX, 0)
            } else {
                paymentScroll.scrollTo(targetX, 0)
            }
        }

        knownPaymentMethods.forEachIndexed { idx, method ->
            val badge = FrameLayout(this).apply {
                contentDescription = method
                isClickable = true
                isFocusable = true
                addView(
                    ImageView(this@AddExpenseActivity).apply {
                        setImageDrawable(SettleUpActivity.paymentBadgeDrawable(method))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
                )
                setOnClickListener {
                    val next = if (selectedPaymentMethod == method) null else method
                    selectedPaymentMethod = next
                    refreshPaymentStrip()
                    if (next != null) {
                        paymentScroll.post { scrollToPaymentBadge(next, smooth = true) }
                    }
                }
            }
            paymentBadgeViews.add(method to badge)
            paymentIconRow.addView(
                badge,
                LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                    if (idx < knownPaymentMethods.lastIndex) marginEnd = dp(9)
                }
            )
        }

        paymentDividerRow.addView(
            paymentLeftLine,
            LinearLayout.LayoutParams(0, dp(1), 1f)
        )
        paymentDividerRow.addView(
            selectedPaymentLabel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        )
        paymentDividerRow.addView(
            paymentRightLine,
            LinearLayout.LayoutParams(0, dp(1), 1f)
        )

        formCard.addView(paymentScroll, margins(bottom = 10))
        formCard.addView(paymentDividerRow, margins(bottom = 12))
        formCard.addView(customPaymentMethodInput, margins(bottom = 12))
        refreshPaymentStrip()
        if (selectedPaymentMethod != null) {
            paymentScroll.post { scrollToPaymentBadge(selectedPaymentMethod, smooth = false) }
        }

        val amountWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (
                    !suppressWatcher &&
                    ::sharedStatusText.isInitialized &&
                    ::splitPayersStatusText.isInitialized &&
                    ::splitStatusText.isInitialized
                ) {
                    if (!payersManuallyEdited) {
                        val total = s?.toString()?.trim()?.toDoubleOrNull() ?: 0.0
                        autoDistributePayersEqual(total)
                    }
                    updateSummaries()
                }
            }
        }
        // Row 1: Amount (left) + Date & time (right)
        val amountDateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        val amountCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        amountLabelText = label("Amount (₹)", 12f, muted, true)
        amountCol.addView(amountLabelText, margins(bottom = 4))
        amountInput = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
            if (initialTotal > 0.0) setText(formatEditableNumber(initialTotal))
            addTextChangedListener(amountWatcher)
        }
        amountCol.addView(
            amountInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        amountDateRow.addView(
            amountCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        )

        initialRawDate = initialRef?.date
        dateTimeEdited = false
        selectedDateTime = initialRef?.let { ExpenseDateTime.parseToCalendar(it.date) }
            ?: ExpenseDateTime.now()
        val dateCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dateCol.addView(label("Date & time", 12f, muted, true), margins(bottom = 4))
        dateCol.addView(
            ExpenseDateTime.buildCombinedPickerField(this, selectedDateTime, compact = true) {
                dateTimeEdited = true
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        amountDateRow.addView(
            dateCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        formCard.addView(amountDateRow, margins(bottom = 12))

        // Row 2: Category (left) + Note OR Sub-category popup selector (right)
        selectedCategory = initialRef?.category?.takeIf { it.isNotBlank() }
        selectedSubcategory = initialRef?.subcategory?.takeIf { it.isNotBlank() }
        val categoryNoteRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        val categoryCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        categoryCol.addView(label("Category", 12f, muted, true), margins(bottom = 4))
        categoryFieldBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
            background = rounded(themePalette.canvas, 14, line)
            contentDescription = "Select category"
            isClickable = true
            isFocusable = true
            setOnClickListener { anchor ->
                PopupMenu(this@AddExpenseActivity, anchor).apply {
                    expenseCategories.forEach { cat ->
                        menu.add(cat).setOnMenuItemClickListener {
                            val changed = !cat.equals(selectedCategory, ignoreCase = true)
                            selectedCategory = cat
                            if (ExpenseSubcategories.findItem(cat, selectedSubcategory) == null) {
                                selectedSubcategory = null
                            }
                            refreshCategoryAndRightSlot()
                            if (changed &&
                                !cat.equals("Other", ignoreCase = true) &&
                                ExpenseSubcategories.itemsFor(cat).isNotEmpty()
                            ) {
                                anchor.post {
                                    if (!isFinishing && !isDestroyed) {
                                        showSubcategoryPopup(cat)
                                    }
                                }
                            }
                            true
                        }
                    }
                }.show()
            }
        }
        categoryFieldText = label("Select", 14.5f, muted, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        categoryFieldBox.addView(
            categoryFieldText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        categoryFieldBox.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable("M6,9L12,15L18,9", muted))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(6) }
        )
        categoryCol.addView(
            categoryFieldBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        categoryNoteRow.addView(
            categoryCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        )

        // Right slot A: Note (shown when no category chosen, "Other" category, or "Other" sub-category)
        noteCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val noteHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        noteLabelText = label("Note (optional)", 12f, muted, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        noteHeaderRow.addView(
            noteLabelText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        switchToSubcategoryLink = TextView(this).apply {
            text = "Sub-category ▾"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            maxLines = 1
            setPadding(dp(4), 0, 0, 0)
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            contentDescription = "Choose a sub-category"
            setOnClickListener {
                val cat = selectedCategory ?: return@setOnClickListener
                showSubcategoryPopup(cat)
            }
        }
        noteHeaderRow.addView(switchToSubcategoryLink)
        noteCol.addView(noteHeaderRow, margins(bottom = 4))
        noteInput = input(
            "What was this for?",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        ).apply {
            initialRef?.let { setText(it.note) }
        }
        noteCol.addView(
            noteInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        categoryNoteRow.addView(
            noteCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        // Right slot B: Sub-category popup selector (shown when a category with sub-categories is selected)
        subcategoryCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        subcategoryCol.addView(label("Sub-category", 12f, muted, true), margins(bottom = 4))
        subcategoryFieldBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, dp(10), 0)
            background = rounded(themePalette.canvas, 14, line)
            contentDescription = "Select sub-category"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val cat = selectedCategory ?: return@setOnClickListener
                showSubcategoryPopup(cat)
            }
        }
        subcategoryFieldIcon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        subcategoryFieldBox.addView(
            subcategoryFieldIcon,
            LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(6) }
        )
        subcategoryFieldText = label("Select", 14.5f, muted, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subcategoryFieldBox.addView(
            subcategoryFieldText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        subcategoryFieldBox.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable("M6,9L12,15L18,9", muted))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(6) }
        )
        subcategoryCol.addView(
            subcategoryFieldBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        categoryNoteRow.addView(
            subcategoryCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        formCard.addView(categoryNoteRow, margins(bottom = 12))
        refreshCategoryAndRightSlot()

        typeToggleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        typeToggleContainer.addView(label("Expense type", 12f, muted, true), margins(bottom = 5))
        val typeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(themePalette.surfaceMuted, 12)
        }
        individualTypeTab = segmentTab("Solo") { switchEntryType(EntryType.INDIVIDUAL) }
        sharedTypeTab = segmentTab("Shared") { switchEntryType(EntryType.SHARED) }
        splitTypeTab = segmentTab("Split") { switchEntryType(EntryType.SPLIT) }
        typeToggle.addView(individualTypeTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        typeToggle.addView(sharedTypeTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        typeToggle.addView(splitTypeTab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        typeToggleContainer.addView(typeToggle, matchWrap())
        formCard.addView(typeToggleContainer, margins(bottom = 12))

        payerSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        payerLabelText = label("Paid by", 12f, muted, true)
        payerSection.addView(payerLabelText, margins(bottom = 4))
        payerInput = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AddExpenseActivity,
                android.R.layout.simple_spinner_dropdown_item,
                availableMembers.map { member ->
                    ExpenseRowUi.displayMemberName(currentGroup, member)
                }
            )
            val selectedIndex = if (initialRef != null) {
                availableMembers.indexOfFirst { it.id == initialRef.paidByMemberId }
            } else {
                availableMembers.indexOfFirst { ExpenseRowUi.isCurrentUser(currentGroup, it) }
            }
            setSelection(selectedIndex.coerceAtLeast(0))
            background = rounded(themePalette.canvas, 14, line)
            setPadding(dp(13), dp(3), dp(13), dp(3))
        }
        payerSection.addView(payerInput, matchWrap())
        formCard.addView(payerSection, matchWrap())
        content.addView(formCard, margins(bottom = 14))

        // --- SHARED CARD (multi-payer contributions) ---
        sharedCard = buildSharedCard(existingSharedByMember, watcher)
        content.addView(sharedCard, margins(bottom = 14))

        // --- SPLIT CARDS (multiple payers, remaining shares show who owes what) ---
        splitPayersCard = buildSplitPayersCard(existingSplitPayersByMember)
        content.addView(splitPayersCard, margins(bottom = 14))

        splitCard = buildSplitCard(existingSplitSharesByMember, watcher)
        content.addView(splitCard, margins(bottom = 14))

        saveButton = Button(this).apply {
            text = "Save Expense"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { saveEntry() }
        }
        content.addView(saveButton, margins(top = 2))

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun buildSharedCard(
        existingSharedByMember: Map<String, Double>,
        watcher: TextWatcher
    ): LinearLayout {
        val cardView = card()
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            label("Paid by", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        sharedTotalText = label("Total: ₹0.00", 14f, accent, true)
        headerRow.addView(sharedTotalText)
        cardView.addView(headerRow, margins(bottom = 10))

        val modeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(themePalette.surfaceMuted, 12)
        }
        sharedAmountModeBtn = segmentTab("Amount (₹)") { switchSharedMode(SharedInputMode.AMOUNT) }
        sharedPercentModeBtn = segmentTab("Percent (%)") { switchSharedMode(SharedInputMode.PERCENT) }
        modeToggle.addView(sharedAmountModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modeToggle.addView(sharedPercentModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        cardView.addView(modeToggle, margins(bottom = 8))

        sharedModeHintText = label("Contributions must add up to the total amount.", 12f, muted, false)
        cardView.addView(sharedModeHintText, margins(bottom = 14))

        sharedContributionInputs.clear()
        sharedCalcLabels.clear()
        availableMembers.forEachIndexed { index, member ->
            val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(memberBadge(baseName), LinearLayout.LayoutParams(dp(38), dp(38)))
            val nameColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, dp(10), 0)
            }
            nameColumn.addView(label(baseName, 14f, ink, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val calcLabel = label("", 11f, muted, false).apply { visibility = View.GONE }
            sharedCalcLabels[member.id] = calcLabel
            nameColumn.addView(calcLabel)
            row.addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val field = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                gravity = Gravity.END
                existingSharedByMember[member.id]?.takeIf { it > 0.0 }?.let {
                    setText(formatEditableNumber(it))
                }
                addTextChangedListener(watcher)
            }
            sharedContributionInputs[member.id] = field
            row.addView(field, LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT))
            cardView.addView(row, margins(bottom = if (index == availableMembers.lastIndex) 14 else 10))
        }

        sharedStatusText = label("Enter a total amount above.", 13f, muted, true)
        cardView.addView(sharedStatusText, matchWrap())
        return cardView
    }

    private fun addMemberIconButton(description: String, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageDrawable(
                ExpenseSubcategories.iconDrawable("M12,5V19M5,12H19", accent)
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = rounded(themePalette.primaryLight, 11)
            contentDescription = description
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun removeMemberIconButton(description: String, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageDrawable(
                ExpenseSubcategories.iconDrawable("M6,6L18,18M18,6L6,18", muted)
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
            contentDescription = description
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun showAddMembersDialog(
        title: String,
        alreadyVisible: Set<String>,
        onAdd: (List<GroupMember>) -> Unit
    ) {
        val remaining = availableMembers.filter { it.id !in alreadyVisible }
        if (remaining.isEmpty()) return
        val names = remaining.map { ExpenseRowUi.displayMemberName(currentGroup, it) }.toTypedArray()
        val checked = BooleanArray(remaining.size)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add") { _, _ ->
                val selected = remaining.filterIndexed { idx, _ -> checked[idx] }
                if (selected.isNotEmpty()) onAdd(selected)
            }
            .show()
    }

    private fun defaultMemberId(): String? =
        availableMembers.firstOrNull { ExpenseRowUi.isCurrentUser(currentGroup, it) }?.id
            ?: availableMembers.firstOrNull()?.id

    private fun isMultiFamilyPayerUi(): Boolean =
        currentGroup?.isMultiFamily == true && familyBuckets.isNotEmpty()

    private fun defaultFamilyPayerKey(): String? {
        val currentMemberId = defaultMemberId()
        return familyBuckets.firstOrNull { bucket -> bucket.members.any { it.id == currentMemberId } }?.key
            ?: familyBuckets.firstOrNull { it.members.isNotEmpty() }?.key
            ?: familyBuckets.firstOrNull()?.key
    }

    private fun includedMembersForBucket(bucket: MultiFamilyHelper.FamilyBucket): List<GroupMember> =
        bucket.members.filter { it.includeInFamilySplit }.ifEmpty { bucket.members }

    private fun selectedTargetIdsForBucket(bucket: MultiFamilyHelper.FamilyBucket): List<String> =
        if (bucket.members.isNotEmpty()) {
            bucket.members.filter { splitMemberChecks[it.id]?.isChecked == true }.map { it.id }
        } else if (bucket.family != null && splitFamilyChecks[bucket.key]?.isChecked == true) {
            listOf(MultiFamilyHelper.familyTargetId(bucket.family.id))
        } else {
            emptyList()
        }

    private fun existingAmountForBucket(
        bucket: MultiFamilyHelper.FamilyBucket,
        existingById: Map<String, Double>
    ): Double {
        val memberSum = bucket.members.sumOf { existingById[it.id] ?: 0.0 }
        val famAmt = bucket.family?.let { existingById[MultiFamilyHelper.familyTargetId(it.id)] ?: 0.0 } ?: 0.0
        return memberSum + famAmt
    }

    private fun showAddFamiliesDialog(
        title: String,
        visibleKeys: Set<String>,
        onAdd: (List<MultiFamilyHelper.FamilyBucket>) -> Unit
    ) {
        val remaining = familyBuckets.filter { it.key !in visibleKeys && (it.members.isNotEmpty() || it.family != null) }
        if (remaining.isEmpty()) {
            Toast.makeText(this, "All families are already added.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = remaining.map { it.name }.toTypedArray()
        val checked = BooleanArray(remaining.size)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add") { _, _ ->
                val selected = remaining.filterIndexed { idx, _ -> checked[idx] }
                if (selected.isNotEmpty()) onAdd(selected)
            }
            .show()
    }

    private fun refreshSplitPayersVisibility() {
        if (::splitPayersAddBtn.isInitialized) {
            splitPayersAddBtn.visibility = View.GONE
        }
    }

    private fun switchPayerMode(target: PayerInputMode) {
        if (payerMode == target || !isMultiFamilyPayerUi()) return
        suppressWatcher = true
        try {
            splitPayerInputs.values.forEach { it.error = null }
            splitFamilyPayerInputs.values.forEach { it.error = null }
            if (target == PayerInputMode.BY_FAMILY) {
                visibleFamilyPayerKeys.clear()
                familyBuckets.forEach { bucket ->
                    val sum = bucket.members.sumOf { m ->
                        if (m.id in visiblePayerIds) {
                            splitPayerInputs[m.id]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        } else 0.0
                    }
                    if (sum > 0.009) {
                        visibleFamilyPayerKeys.add(bucket.key)
                        splitFamilyPayerInputs[bucket.key]?.setText(formatEditableNumber(sum))
                    } else {
                        splitFamilyPayerInputs[bucket.key]?.setText("")
                    }
                }
                if (visibleFamilyPayerKeys.isEmpty()) {
                    defaultFamilyPayerKey()?.let { visibleFamilyPayerKeys.add(it) }
                }
            } else {
                visiblePayerIds.clear()
                familyBuckets.forEach { bucket ->
                    if (bucket.key !in visibleFamilyPayerKeys) return@forEach
                    val famAmt = splitFamilyPayerInputs[bucket.key]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    if (famAmt > 0.009 && bucket.members.isNotEmpty()) {
                        allocateEqualPaise(famAmt, includedMembersForBucket(bucket)).forEach { (mid, amt) ->
                            visiblePayerIds.add(mid)
                            splitPayerInputs[mid]?.setText(formatEditableNumber(amt))
                        }
                    }
                }
                if (visiblePayerIds.isEmpty()) {
                    defaultMemberId()?.let { visiblePayerIds.add(it) }
                }
            }
            payerMode = target
        } finally {
            suppressWatcher = false
        }
        updatePayerModeUi()
        updateSummaries()
    }

    private fun updatePayerModeUi() {
        val multiFam = isMultiFamilyPayerUi()
        val byFamily = multiFam && payerMode == PayerInputMode.BY_FAMILY
        payerByFamilyModeBtn?.apply {
            background = if (byFamily) rounded(green, 9) else null
            setTextColor(if (byFamily) Color.WHITE else ink)
        }
        payerByMemberModeBtn?.apply {
            background = if (!byFamily) rounded(green, 9) else null
            setTextColor(if (!byFamily) Color.WHITE else ink)
        }
        if (::splitPayersHintText.isInitialized) {
            splitPayersHintText.text = "Tap a member to select and enter the amount they paid."
        }
        refreshSplitPayersVisibility()
    }

    private fun autoDistributePayersEqual(total: Double) {
        suppressWatcher = true
        try {
            if (isMultiFamilyPayerUi() && payerMode == PayerInputMode.BY_FAMILY) {
                val visibleBuckets = familyBuckets.filter { it.key in visibleFamilyPayerKeys }
                if (total <= 0.0 || visibleBuckets.isEmpty()) {
                    visibleBuckets.forEach { bucket ->
                        splitFamilyPayerInputs[bucket.key]?.apply {
                            setText("")
                            error = null
                        }
                    }
                    return
                }
                val totalPaise = (total * 100.0).roundToLong()
                val base = totalPaise / visibleBuckets.size
                var remainder = totalPaise % visibleBuckets.size
                visibleBuckets.forEach { bucket ->
                    val paise = base + if (remainder > 0L) {
                        remainder -= 1L
                        1L
                    } else {
                        0L
                    }
                    splitFamilyPayerInputs[bucket.key]?.apply {
                        setText(formatEditableNumber(paise / 100.0))
                        error = null
                    }
                }
            } else {
                val visibleMembers = availableMembers.filter { it.id in visiblePayerIds }
                if (total <= 0.0 || visibleMembers.isEmpty()) {
                    visibleMembers.forEach { member ->
                        splitPayerInputs[member.id]?.apply {
                            setText("")
                            error = null
                        }
                    }
                    return
                }
                val shares = allocateEqualPaise(total, visibleMembers)
                visibleMembers.forEach { member ->
                    val amt = shares[member.id] ?: 0.0
                    splitPayerInputs[member.id]?.apply {
                        setText(if (amt > 0.0) formatEditableNumber(amt) else "")
                        error = null
                    }
                }
            }
        } finally {
            suppressWatcher = false
        }
    }

    private fun buildSplitPayersCard(
        existingSplitPayersByMember: Map<String, Double>
    ): LinearLayout {
        val cardView = card()
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            label("Paid by", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        splitPayersTotalText = label("Total: ₹0.00", 13f, accent, true)
        headerRow.addView(splitPayersTotalText)
        val payerWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!suppressWatcher && ::splitPayersStatusText.isInitialized) {
                    payersManuallyEdited = true
                    updateSummaries()
                }
            }
        }

        splitPayersAddBtn = addMemberIconButton("Add payer") {
            if (isMultiFamilyPayerUi() && payerMode == PayerInputMode.BY_FAMILY) {
                showAddFamiliesDialog("Add paying sub-group", visibleFamilyPayerKeys) { selected ->
                    selected.forEach { visibleFamilyPayerKeys.add(it.key) }
                    payersManuallyEdited = false
                    refreshSplitPayersVisibility()
                    autoDistributePayersEqual(amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0)
                    updateSummaries()
                }
            } else {
                showAddMembersDialog("Add who paid", visiblePayerIds) { selected ->
                    selected.forEach { visiblePayerIds.add(it.id) }
                    payersManuallyEdited = false
                    refreshSplitPayersVisibility()
                    autoDistributePayersEqual(amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0)
                    updateSummaries()
                }
            }
        }
        headerRow.addView(
            splitPayersAddBtn,
            LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(8) }
        )
        cardView.addView(headerRow, margins(bottom = 8))

        payerByFamilyModeBtn = null
        payerByMemberModeBtn = null

        splitPayersHintText = label("Split equally among payers by default. Tap + to add more.", 12f, muted, false)
        cardView.addView(splitPayersHintText, margins(bottom = 14))

        visiblePayerIds.clear()
        val initialPayerEntries = existingSplitPayersByMember.filterValues { it > 0.0 }
        val initialPayers = initialPayerEntries.keys
        payersManuallyEdited = if (initialPayerEntries.size <= 1) {
            false
        } else {
            val totalInitial = initialPayerEntries.values.sum()
            val equalShare = totalInitial / initialPayerEntries.size
            initialPayerEntries.values.any { abs(it - equalShare) > 0.02 }
        }
        if (initialPayers.isNotEmpty()) {
            visiblePayerIds.addAll(initialPayers)
        } else {
            defaultMemberId()?.let { visiblePayerIds.add(it) }
        }

        visibleFamilyPayerKeys.clear()
        splitFamilyPayerRows.clear()
        splitFamilyPayerInputs.clear()
        splitFamilyPayerRemoveBtns.clear()
        splitFamilyPayerCalcLabels.clear()
        splitPayerRows.clear()
        splitPayerInputs.clear()
        splitPayerRemoveBtns.clear()

        splitPayersAddBtn.visibility = View.GONE
        onLedgerPayerSummaryChanged = null

        val isMultiFam = isMultiFamilyPayerUi()
        val orderedBuckets = if (isMultiFam) {
            ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(currentGroup, familyBuckets)
        } else {
            emptyList()
        }
        val groupSubtotalLabels = linkedMapOf<String, TextView>()
        val cardStateUpdaters = linkedMapOf<String, () -> Unit>()

        fun updateGroupSubtotals() {
            if (!isMultiFam) return
            orderedBuckets.forEach { bucket ->
                val sum = bucket.members.sumOf { m ->
                    if (m.id in visiblePayerIds) {
                        splitPayerInputs[m.id]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    } else 0.0
                }
                groupSubtotalLabels[bucket.key]?.apply {
                    if (sum > 0.009) {
                        text = "₹${formatEditableNumber(sum)}"
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }
            }
        }

        fun refreshAllCandidateCards() {
            cardStateUpdaters.values.forEach { it() }
            updateGroupSubtotals()
        }

        fun appendPayerGrid(membersList: List<GroupMember>) {
            val cols = 3
            val rows = membersList.chunked(cols)
            rows.forEachIndexed { rowIdx, rowMembers ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (colIdx in 0 until cols) {
                    val member = rowMembers.getOrNull(colIdx)
                    val lp = LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                        if (colIdx > 0) marginStart = dp(3)
                        if (colIdx < cols - 1) marginEnd = dp(3)
                    }
                    if (member == null) {
                        row.addView(View(this), lp)
                        continue
                    }
                    val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)

                    val tile = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        isClickable = true
                        isFocusable = true
                    }
                    val nameView = label(baseName, 12f, ink, true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        isClickable = true
                        isFocusable = true
                    }
                    tile.addView(nameView, margins(bottom = 5))

                    val field = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                        gravity = Gravity.CENTER
                        textSize = 12.5f
                        setPadding(dp(4), dp(2), dp(4), dp(2))
                        existingSplitPayersByMember[member.id]?.takeIf { it > 0.0 }?.let {
                            setText(formatEditableNumber(it))
                        }
                        addTextChangedListener(payerWatcher)
                    }
                    splitPayerInputs[member.id] = field

                    val fieldWrap = FrameLayout(this)
                    fieldWrap.addView(
                        field,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    val clickOverlay = View(this).apply {
                        isClickable = true
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                    fieldWrap.addView(
                        clickOverlay,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    tile.addView(fieldWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))

                    val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
                    val updateCardState = {
                        val selected = member.id in visiblePayerIds
                        tile.background = GradientDrawable().apply {
                            setColor(if (selected) themePalette.primaryLight else themePalette.canvas)
                            cornerRadius = dp(12).toFloat()
                            setStroke(if (selected) strokePx else dp(1), if (selected) accent else line)
                        }
                        nameView.setTextColor(if (selected) accent else ink)
                        field.isEnabled = selected
                        field.alpha = if (selected) 1f else 0.5f
                        field.background = rounded(
                            if (selected) themePalette.surface else themePalette.surfaceMuted,
                            8,
                            line
                        )
                        clickOverlay.visibility = if (selected) View.GONE else View.VISIBLE
                    }
                    cardStateUpdaters[member.id] = updateCardState

                    val toggleSelection = {
                        val wasSelected = member.id in visiblePayerIds
                        if (wasSelected) {
                            suppressWatcher = true
                            try {
                                field.setText("")
                                field.error = null
                            } finally {
                                suppressWatcher = false
                            }
                            visiblePayerIds.remove(member.id)
                            if (!payersManuallyEdited) {
                                autoDistributePayersEqual(
                                    amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
                                )
                            }
                        } else {
                            visiblePayerIds.add(member.id)
                            if (!payersManuallyEdited) {
                                autoDistributePayersEqual(
                                    amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
                                )
                            }
                        }
                        refreshAllCandidateCards()
                        updateSummaries()
                        if (!wasSelected && payersManuallyEdited) {
                            field.post { field.requestFocus() }
                        }
                    }

                    tile.setOnClickListener { toggleSelection() }
                    nameView.setOnClickListener { toggleSelection() }
                    clickOverlay.setOnClickListener { toggleSelection() }

                    row.addView(tile, lp)
                }
                cardView.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 6 else 4))
            }
        }

        if (isMultiFam) {
            orderedBuckets.forEachIndexed { bIdx, bucket ->
                if (bucket.members.isEmpty()) return@forEachIndexed
                val groupHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                groupHeader.addView(
                    label(bucket.name.uppercase(Locale.getDefault()), 10.5f, muted, true).apply {
                        letterSpacing = 0.08f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                val subtotalLbl = label("", 11.5f, accent, true).apply {
                    visibility = View.GONE
                }
                groupSubtotalLabels[bucket.key] = subtotalLbl
                groupHeader.addView(subtotalLbl)
                cardView.addView(groupHeader, margins(top = if (bIdx == 0) 0 else 10, bottom = 7))
                appendPayerGrid(bucket.members)
            }
            onLedgerPayerSummaryChanged = { updateGroupSubtotals() }
        } else {
            appendPayerGrid(ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, availableMembers))
        }
        refreshAllCandidateCards()

        splitPayersStatusText = label("Enter a total amount above.", 13f, muted, true)
        cardView.addView(splitPayersStatusText, margins(top = 4))
        updatePayerModeUi()
        return cardView
    }

    private fun buildSplitCard(
        existingSplitSharesByMember: Map<String, Double>,
        watcher: TextWatcher
    ): LinearLayout {
        val cardView = card()
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            label("Split Among", 17f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        splitTotalText = label("Total: ₹0.00", 14f, accent, true)
        headerRow.addView(splitTotalText)
        cardView.addView(headerRow, margins(bottom = 10))

        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true && familyBuckets.isNotEmpty()
        val modeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        if (isMultiFamilyGroup) {
            splitEqualPersonModeBtn = segmentTab("Equal per\nperson") { switchSplitMode(SplitInputMode.EQUAL_PERSON) }.apply {
                textSize = 12f
                minHeight = dp(42)
                maxLines = 2
            }
            splitEqualFamilyModeBtn = segmentTab("Equal per\nsub-group") { switchSplitMode(SplitInputMode.EQUAL_FAMILY) }.apply {
                textSize = 12f
                minHeight = dp(42)
                maxLines = 2
            }
            splitUnequalModeBtn = segmentTab("Unequally") {
                if (splitMode != SplitInputMode.AMOUNT && splitMode != SplitInputMode.PERCENT) {
                    switchSplitMode(lastUnequalMode)
                }
            }.apply {
                textSize = 12f
                minHeight = dp(42)
                maxLines = 2
            }
            modeToggle.addView(
                splitEqualPersonModeBtn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )
            modeToggle.addView(
                splitEqualFamilyModeBtn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )
        } else {
            splitEqualFamilyModeBtn = null
            splitEqualPersonModeBtn = segmentTab("Equal") { switchSplitMode(SplitInputMode.EQUAL_PERSON) }
            splitUnequalModeBtn = segmentTab("Unequally") {
                if (splitMode != SplitInputMode.AMOUNT && splitMode != SplitInputMode.PERCENT) {
                    switchSplitMode(lastUnequalMode)
                }
            }
            modeToggle.addView(
                splitEqualPersonModeBtn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginEnd = dp(8)
                }
            )
        }
        modeToggle.addView(
            splitUnequalModeBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        cardView.addView(modeToggle, margins(bottom = 10))

        splitUnequalSubToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        splitAmountModeBtn = segmentTab("Amount (₹)") { switchSplitMode(SplitInputMode.AMOUNT) }
        splitPercentModeBtn = segmentTab("Percent (%)") { switchSplitMode(SplitInputMode.PERCENT) }
        splitUnequalSubToggle.addView(
            splitAmountModeBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        )
        splitUnequalSubToggle.addView(splitPercentModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        cardView.addView(splitUnequalSubToggle, margins(bottom = 10))

        splitModeHintText = label("Selected people owe an equal share of the total.", 12f, muted, false)
        cardView.addView(splitModeHintText, margins(bottom = 14))

        splitMemberChecks.clear()
        splitShareInputs.clear()
        splitCalcLabels.clear()
        splitFamilyChecks.clear()
        splitFamilyRatioInputs.clear()
        splitFamilyCalcLabels.clear()
        splitCardUpdaters.clear()
        val hasExistingShares = existingSplitSharesByMember.isNotEmpty()
        val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)

        fun appendSplitGrid(membersList: List<GroupMember>, bucketKey: String?) {
            val cols = 3
            val rows = membersList.chunked(cols)
            rows.forEachIndexed { rowIdx, rowMembers ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (colIdx in 0 until cols) {
                    val member = rowMembers.getOrNull(colIdx)
                    val lp = LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                        if (colIdx > 0) marginStart = dp(3)
                        if (colIdx < cols - 1) marginEnd = dp(3)
                    }
                    if (member == null) {
                        row.addView(View(this), lp)
                        continue
                    }
                    val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)

                    val tile = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        isClickable = true
                        isFocusable = true
                    }
                    val nameView = label(baseName, 12f, ink, true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        isClickable = true
                        isFocusable = true
                    }
                    tile.addView(nameView, margins(bottom = 5))

                    val shareField = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                        gravity = Gravity.CENTER
                        textSize = 12.5f
                        setPadding(dp(4), dp(2), dp(4), dp(2))
                        existingSplitSharesByMember[member.id]?.takeIf { it > 0.0 }?.let {
                            setText(formatEditableNumber(it))
                        }
                        addTextChangedListener(watcher)
                    }
                    splitShareInputs[member.id] = shareField

                    val readOnlyShare = label("—", 12f, accent, true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        background = rounded(themePalette.surface, 8, line)
                        visibility = View.GONE
                    }
                    splitCalcLabels[member.id] = readOnlyShare

                    val valueWrap = FrameLayout(this)
                    valueWrap.addView(
                        shareField,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    valueWrap.addView(
                        readOnlyShare,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    val clickOverlay = View(this).apply {
                        isClickable = true
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                    valueWrap.addView(
                        clickOverlay,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                    tile.addView(valueWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))

                    // Hidden CheckBox preserves existing split math/selection maps untouched.
                    val check = CheckBox(this).apply {
                        val anyIncluded = membersList.any { it.includeInFamilySplit }
                        isChecked = if (hasExistingShares) {
                            (existingSplitSharesByMember[member.id] ?: 0.0) > 0.0
                        } else {
                            !anyIncluded || member.includeInFamilySplit
                        }
                        setOnCheckedChangeListener { _, checked ->
                            if (!suppressWatcher) {
                                if (!checked) {
                                    suppressWatcher = true
                                    try {
                                        shareField.setText("")
                                        shareField.error = null
                                    } finally {
                                        suppressWatcher = false
                                    }
                                }
                                if (bucketKey != null) {
                                    val bucketMembers = familyBuckets.firstOrNull { it.key == bucketKey }?.members.orEmpty()
                                    suppressWatcher = true
                                    try {
                                        splitFamilyChecks[bucketKey]?.isChecked =
                                            bucketMembers.any { splitMemberChecks[it.id]?.isChecked == true }
                                    } finally {
                                        suppressWatcher = false
                                    }
                                }
                                updateCurrentTabSelectionFromViews()
                                updateSplitModeUi()
                                updateSummaries()
                            }
                        }
                    }
                    splitMemberChecks[member.id] = check

                    val updateCardState = {
                        val checked = check.isChecked
                        val isUnequal = splitMode == SplitInputMode.AMOUNT || splitMode == SplitInputMode.PERCENT
                        tile.background = GradientDrawable().apply {
                            setColor(if (checked) themePalette.primaryLight else themePalette.canvas)
                            cornerRadius = dp(12).toFloat()
                            setStroke(if (checked) strokePx else dp(1), if (checked) accent else line)
                        }
                        nameView.setTextColor(if (checked) accent else ink)
                        shareField.visibility = if (isUnequal) View.VISIBLE else View.GONE
                        shareField.isEnabled = checked && isUnequal
                        shareField.alpha = if (checked) 1f else 0.5f
                        shareField.hint = if (splitMode == SplitInputMode.PERCENT) "0%" else "0.00"
                        shareField.background = rounded(
                            if (checked) themePalette.surface else themePalette.surfaceMuted,
                            8,
                            line
                        )
                        readOnlyShare.visibility = if (isUnequal) View.GONE else View.VISIBLE
                        if (!isUnequal) {
                            if (!checked) {
                                readOnlyShare.text = "—"
                                readOnlyShare.setTextColor(muted)
                                readOnlyShare.background = rounded(themePalette.surfaceMuted, 8, line)
                            } else {
                                readOnlyShare.setTextColor(accent)
                                readOnlyShare.background = rounded(themePalette.surface, 8, line)
                            }
                        }
                        clickOverlay.visibility = if (checked && isUnequal) View.GONE else View.VISIBLE
                    }
                    splitCardUpdaters[member.id] = updateCardState

                    val toggleSelection = {
                        val willCheck = !check.isChecked
                        check.isChecked = willCheck
                        if (willCheck && (splitMode == SplitInputMode.AMOUNT || splitMode == SplitInputMode.PERCENT)) {
                            shareField.post { shareField.requestFocus() }
                        }
                    }
                    tile.setOnClickListener { toggleSelection() }
                    nameView.setOnClickListener { toggleSelection() }
                    clickOverlay.setOnClickListener { toggleSelection() }

                    row.addView(tile, lp)
                }
                cardView.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 6 else 4))
            }
        }

        if (isMultiFamilyGroup) {
            val orderedBuckets = ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(currentGroup, familyBuckets)
            orderedBuckets.forEachIndexed { fIdx, bucket ->
                val canSelectBucket = bucket.members.isNotEmpty() || bucket.family != null
                val anyMemberPreChecked = if (!canSelectBucket) {
                    false
                } else if (hasExistingShares) {
                    existingAmountForBucket(bucket, existingSplitSharesByMember) > 0.0
                } else {
                    true
                }
                val famCheck = CheckBox(this).apply {
                    isEnabled = canSelectBucket
                    isChecked = anyMemberPreChecked
                    setOnCheckedChangeListener { _, checked ->
                        if (!suppressWatcher) {
                            suppressWatcher = true
                            try {
                                bucket.members.forEach { m ->
                                    splitMemberChecks[m.id]?.isChecked = checked
                                    if (!checked) {
                                        splitShareInputs[m.id]?.setText("")
                                        splitShareInputs[m.id]?.error = null
                                    }
                                }
                            } finally {
                                suppressWatcher = false
                            }
                            updateCurrentTabSelectionFromViews()
                            updateSplitModeUi()
                            updateSummaries()
                        }
                    }
                }
                splitFamilyChecks[bucket.key] = famCheck

                val famRatioField = input("1", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                    setText(formatEditableNumber(bucket.effectiveRatio))
                    visibility = View.GONE
                }
                splitFamilyRatioInputs[bucket.key] = famRatioField

                val groupHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = canSelectBucket
                    isFocusable = canSelectBucket
                    setOnClickListener {
                        if (canSelectBucket) {
                            famCheck.isChecked = !famCheck.isChecked
                        }
                    }
                }
                groupHeader.addView(
                    label(bucket.name.uppercase(Locale.getDefault()), 10.5f, muted, true).apply {
                        letterSpacing = 0.08f
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                val famCalc = label("", 11.5f, accent, true)
                splitFamilyCalcLabels[bucket.key] = famCalc
                groupHeader.addView(famCalc)
                cardView.addView(groupHeader, margins(top = if (fIdx == 0) 0 else 10, bottom = 7))

                if (bucket.members.isEmpty()) {
                    cardView.addView(
                        label("Included as a sub-group (no members yet).", 11.5f, muted, false),
                        margins(bottom = 4)
                    )
                } else {
                    appendSplitGrid(bucket.members, bucket.key)
                }
            }
        } else {
            appendSplitGrid(ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, availableMembers), null)
        }

        seedSplitSelectionsFromCurrentViews()
        splitStatusText = label("Select members to split among.", 13f, muted, true)
        cardView.addView(splitStatusText, margins(top = 6))
        return cardView
    }

    private fun switchEntryType(target: EntryType) {
        if (selectedType == target) return
        val total = amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
        if (target == EntryType.SHARED && isEditSingleMode && editingExpense != null) {
            val anyFilled = sharedContributionInputs.values.any { it.text.toString().isNotBlank() }
            if (!anyFilled && total > 0.0) {
                suppressWatcher = true
                try {
                    sharedContributionInputs[editingExpense!!.paidByMemberId]?.setText(formatEditableNumber(total))
                } finally {
                    suppressWatcher = false
                }
            }
        }
        if (target == EntryType.SPLIT) {
            val anyFilled = splitPayerInputs.values.any { it.text.toString().isNotBlank() }
            if (!anyFilled && total > 0.0) {
                val defaultPayerId = editingExpense?.paidByMemberId
                    ?: availableMembers.getOrNull(payerInput.selectedItemPosition)?.id
                if (defaultPayerId != null) {
                    suppressWatcher = true
                    try {
                        splitPayerInputs[defaultPayerId]?.setText(formatEditableNumber(total))
                    } finally {
                        suppressWatcher = false
                    }
                }
            }
        }
        selectedType = target
        updateTypeUi()
        updateSharedModeUi()
        updateSplitModeUi()
        updateSummaries()
    }

    private val isSinglePersonGroup: Boolean
        get() {
            if (currentGroup?.isPersonal == true) return true
            val hasMultipleFamilies = currentGroup?.isMultiFamily == true && availableFamilies.size > 1
            return availableMembers.size <= 1 && !hasMultipleFamilies
        }

    private fun updateTypeUi() {
        val singlePerson = isSinglePersonGroup
        val effectiveType = if (singlePerson) EntryType.INDIVIDUAL else EntryType.SPLIT

        typeToggleContainer.visibility = View.GONE
        payerSection.visibility = View.GONE
        payerLabelText.text = "Paid by"

        sharedCard.visibility = View.GONE
        splitPayersCard.visibility = if (!singlePerson) View.VISIBLE else View.GONE
        splitCard.visibility = if (!singlePerson) View.VISIBLE else View.GONE

        titleText.text = if (isEditMode) "Edit Expense" else "Add Expense"
        cardTitleText.text = "Expense details"
        cardSubtitleText.text = if (singlePerson) {
            "Keep track of the little things."
        } else {
            "Enter total, who paid, and how to split."
        }
        amountLabelText.text = if (effectiveType == EntryType.INDIVIDUAL) "Amount (₹)" else "Total amount (₹)"
        saveButton.text = if (isEditMode) "Update Expense" else "Save Expense"
    }

    private fun switchSharedMode(target: SharedInputMode) {
        if (sharedMode == target) return
        val total = amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
        suppressWatcher = true
        try {
            sharedContributionInputs.values.forEach { field ->
                field.error = null
                val value = field.text.toString().trim().toDoubleOrNull()
                if (value != null && value > 0.0 && total > 0.0) {
                    val converted = if (target == SharedInputMode.PERCENT) {
                        (value / total) * 100.0
                    } else {
                        (total * value) / 100.0
                    }
                    field.setText(formatEditableNumber(converted))
                }
            }
            sharedMode = target
        } finally {
            suppressWatcher = false
        }
        updateSharedModeUi()
        updateSummaries()
    }

    private fun updateSharedModeUi() {
        val isPercent = sharedMode == SharedInputMode.PERCENT
        sharedAmountModeBtn.background = if (!isPercent) rounded(green, 9) else null
        sharedAmountModeBtn.setTextColor(if (!isPercent) Color.WHITE else ink)
        sharedPercentModeBtn.background = if (isPercent) rounded(green, 9) else null
        sharedPercentModeBtn.setTextColor(if (isPercent) Color.WHITE else ink)
        sharedModeHintText.text = if (isPercent) {
            "Percentages must add up to 100%."
        } else {
            "Contributions must add up to the total amount."
        }
        sharedContributionInputs.values.forEach { it.hint = if (isPercent) "0%" else "0.00" }
        sharedCalcLabels.values.forEach { it.visibility = if (isPercent) View.VISIBLE else View.GONE }
    }

    private fun isMultiFamilySplitUi(): Boolean =
        currentGroup?.isMultiFamily == true && familyBuckets.isNotEmpty()

    private fun selectionTabFor(mode: SplitInputMode): SplitSelectionTab = when (mode) {
        SplitInputMode.EQUAL_FAMILY -> SplitSelectionTab.EQUAL_FAMILY
        SplitInputMode.EQUAL_PERSON -> SplitSelectionTab.EQUAL_PERSON
        SplitInputMode.AMOUNT, SplitInputMode.PERCENT -> SplitSelectionTab.UNEQUAL
    }

    private fun seedSplitSelectionsFromCurrentViews() {
        val checkedMembers = splitMemberChecks.filterValues { it.isChecked }.keys
        val checkedFamilies = splitFamilyChecks.filterValues { it.isChecked }.keys
        splitSelectionByTab.clear()
        splitFamilySelectionByTab.clear()
        SplitSelectionTab.entries.forEach { tab ->
            splitSelectionByTab[tab] = checkedMembers.toMutableSet()
            splitFamilySelectionByTab[tab] = checkedFamilies.toMutableSet()
        }
    }

    private fun updateCurrentTabSelectionFromViews() {
        val tab = selectionTabFor(splitMode)
        splitSelectionByTab[tab] = splitMemberChecks.filterValues { it.isChecked }.keys.toMutableSet()
        splitFamilySelectionByTab[tab] = splitFamilyChecks.filterValues { it.isChecked }.keys.toMutableSet()
    }

    private fun applyTabSelectionToViews(tab: SplitSelectionTab) {
        val savedMembers = splitSelectionByTab[tab] ?: return
        val savedFamilies = splitFamilySelectionByTab[tab].orEmpty()
        splitMemberChecks.forEach { (id, check) ->
            val checked = id in savedMembers
            check.isChecked = checked
            if (!checked) {
                splitShareInputs[id]?.setText("")
                splitShareInputs[id]?.error = null
            }
        }
        splitFamilyChecks.forEach { (key, check) ->
            val bucket = familyBuckets.firstOrNull { it.key == key }
            check.isChecked = if (bucket != null && bucket.members.isNotEmpty()) {
                bucket.members.any { it.id in savedMembers }
            } else {
                key in savedFamilies
            }
        }
    }

    private fun switchSplitMode(target: SplitInputMode) {
        if (splitMode == target) return
        val previous = splitMode
        val previousTab = selectionTabFor(previous)
        val targetTab = selectionTabFor(target)
        val total = amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
        val multiFam = isMultiFamilySplitUi()
        suppressWatcher = true
        try {
            updateCurrentTabSelectionFromViews()
            if (previousTab != targetTab) {
                applyTabSelectionToViews(targetTab)
            }
            val checkedMembers = availableMembers.filter { splitMemberChecks[it.id]?.isChecked == true }
            splitShareInputs.values.forEach { it.error = null }
            splitFamilyRatioInputs.values.forEach { it.error = null }
            when (target) {
                SplitInputMode.EQUAL_FAMILY, SplitInputMode.EQUAL_PERSON -> {
                    // Shares are auto-calculated in updateSummaries()
                }
                SplitInputMode.AMOUNT -> {
                    if (multiFam && previous == SplitInputMode.EQUAL_FAMILY && total > 0.0) {
                        val activeFamilies = familyBuckets.mapNotNull { bucket ->
                            val targetIds = selectedTargetIdsForBucket(bucket)
                            if (targetIds.isEmpty()) null else targetIds to 1.0
                        }
                        MultiFamilyHelper.allocateFamilyTargetRatioPaise(total, activeFamilies).forEach { (id, amt) ->
                            splitShareInputs[id]?.setText(formatEditableNumber(amt))
                        }
                    } else if (previous == SplitInputMode.PERCENT) {
                        checkedMembers.forEach { m ->
                            val pct = splitShareInputs[m.id]?.text?.toString()?.trim()?.toDoubleOrNull()
                            if (pct != null && pct > 0.0 && total > 0.0) {
                                splitShareInputs[m.id]?.setText(formatEditableNumber((total * pct) / 100.0))
                            }
                        }
                    } else if (previous == SplitInputMode.EQUAL_PERSON && total > 0.0 && checkedMembers.isNotEmpty()) {
                        allocateEqualPaise(total, checkedMembers).forEach { (id, amt) ->
                            splitShareInputs[id]?.setText(formatEditableNumber(amt))
                        }
                    }
                    lastUnequalMode = SplitInputMode.AMOUNT
                }
                SplitInputMode.PERCENT -> {
                    if (multiFam && previous == SplitInputMode.EQUAL_FAMILY) {
                        val activeFamilies = familyBuckets.mapNotNull { bucket ->
                            val targetIds = selectedTargetIdsForBucket(bucket)
                            if (targetIds.isEmpty()) null else targetIds to 1.0
                        }
                        MultiFamilyHelper.allocateFamilyTargetRatioPaise(100.0, activeFamilies).forEach { (id, pct) ->
                            splitShareInputs[id]?.setText(formatEditableNumber(pct))
                        }
                    } else if (previous == SplitInputMode.AMOUNT && total > 0.0) {
                        checkedMembers.forEach { m ->
                            val amt = splitShareInputs[m.id]?.text?.toString()?.trim()?.toDoubleOrNull()
                            if (amt != null && amt > 0.0) {
                                splitShareInputs[m.id]?.setText(formatEditableNumber((amt / total) * 100.0))
                            }
                        }
                    } else if (previous == SplitInputMode.EQUAL_PERSON && checkedMembers.isNotEmpty()) {
                        allocateEqualTargetPaise(100.0, checkedMembers.map { it.id }).forEach { (id, pct) ->
                            splitShareInputs[id]?.setText(formatEditableNumber(pct))
                        }
                    }
                    lastUnequalMode = SplitInputMode.PERCENT
                }
            }
            splitMode = target
        } finally {
            suppressWatcher = false
        }
        updateSplitModeUi()
        updateSummaries()
    }

    private fun updateSplitModeUi() {
        fun style(tab: TextView?, active: Boolean) {
            tab ?: return
            tab.background = if (active) rounded(green, 11) else rounded(themePalette.canvas, 11, line)
            tab.setTextColor(if (active) Color.WHITE else ink)
        }
        val isUnequal = splitMode == SplitInputMode.AMOUNT || splitMode == SplitInputMode.PERCENT
        style(splitEqualFamilyModeBtn, splitMode == SplitInputMode.EQUAL_FAMILY)
        style(splitEqualPersonModeBtn, splitMode == SplitInputMode.EQUAL_PERSON)
        style(splitUnequalModeBtn, isUnequal)
        splitUnequalSubToggle.visibility = if (isUnequal) View.VISIBLE else View.GONE
        style(splitAmountModeBtn, splitMode == SplitInputMode.AMOUNT)
        style(splitPercentModeBtn, splitMode == SplitInputMode.PERCENT)

        val multiFam = isMultiFamilySplitUi()
        splitModeHintText.text = when (splitMode) {
            SplitInputMode.EQUAL_FAMILY ->
                "Split equally across selected sub-groups, and equally among members inside each."
            SplitInputMode.EQUAL_PERSON -> if (multiFam) {
                "Split equally across all selected people, regardless of sub-group."
            } else {
                "Selected people owe an equal share of the total."
            }
            SplitInputMode.AMOUNT -> "Enter each person's exact share (must match total)."
            SplitInputMode.PERCENT -> "Enter each person's percentage (must add up to 100%)."
        }

        splitCardUpdaters.values.forEach { it() }
        if (multiFam) {
            familyBuckets.forEach { bucket ->
                splitFamilyRatioInputs[bucket.key]?.visibility = View.GONE
                splitFamilyCalcLabels[bucket.key]?.visibility = View.VISIBLE
            }
        }
    }

    private fun updateSummaries() {
        val total = amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0
        updateSharedSummary(total)
        updateSplitPayersSummary(total)
        updateSplitSummary(total)
    }

    private fun updateSplitPayersSummary(total: Double) {
        splitPayersTotalText.text = "Total: ₹${formatAmount(total.coerceAtLeast(0.0))}"
        var sum = 0.0
        var hasInvalid = false
        if (isMultiFamilyPayerUi() && payerMode == PayerInputMode.BY_FAMILY) {
            familyBuckets.forEach { bucket ->
                if (bucket.key !in visibleFamilyPayerKeys) return@forEach
                val raw = splitFamilyPayerInputs[bucket.key]?.text?.toString()?.trim().orEmpty()
                val value = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    hasInvalid = true; 0.0
                }
                if (value < 0.0) hasInvalid = true
                val clean = value.coerceAtLeast(0.0)
                sum += clean
                val count = bucket.members.size
                val includedCount = includedMembersForBucket(bucket).size
                val labelText = when {
                    count == 0 -> "Paid as sub-group"
                    includedCount == 1 && count > 1 -> "1 of $count included"
                    count == 1 -> "1 member"
                    clean > 0.0 && includedCount < count -> "$includedCount of $count included · ₹${formatAmount(clean / includedCount)} each paid"
                    clean > 0.0 -> "$count members · ₹${formatAmount(clean / count)} each paid"
                    includedCount < count -> "$includedCount of $count included · paid equally"
                    else -> "$count members · paid equally"
                }
                splitFamilyPayerCalcLabels[bucket.key]?.text = labelText
            }
        } else {
            splitPayerInputs.forEach { (memberId, field) ->
                if (memberId !in visiblePayerIds) return@forEach
                val raw = field.text.toString().trim()
                val value = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    hasInvalid = true; 0.0
                }
                if (value < 0.0) hasInvalid = true
                sum += value.coerceAtLeast(0.0)
            }
        }
        applyAmountStatus(splitPayersStatusText, total, sum, hasInvalid)
        onLedgerPayerSummaryChanged?.invoke()
    }

    private fun updateSharedSummary(total: Double) {
        sharedTotalText.text = "Total: ₹${formatAmount(total.coerceAtLeast(0.0))}"
        val parsed = linkedMapOf<String, Double>()
        var hasInvalid = false
        sharedContributionInputs.forEach { (memberId, field) ->
            val raw = field.text.toString().trim()
            val value = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                hasInvalid = true; 0.0
            }
            if (value < 0.0) hasInvalid = true
            parsed[memberId] = value.coerceAtLeast(0.0)
        }

        if (sharedMode == SharedInputMode.PERCENT) {
            val pctSum = parsed.values.sum()
            parsed.forEach { (id, pct) ->
                val share = if (total > 0.0) (total * pct) / 100.0 else 0.0
                sharedCalcLabels[id]?.text = "₹${formatAmount(share)}"
            }
            applyPercentStatus(sharedStatusText, total, pctSum, hasInvalid)
        } else {
            applyAmountStatus(sharedStatusText, total, parsed.values.sum(), hasInvalid)
        }
    }

    private fun updateSplitSummary(total: Double) {
        splitTotalText.text = "Total: ₹${formatAmount(total.coerceAtLeast(0.0))}"
        val checkedMembers = availableMembers.filter { splitMemberChecks[it.id]?.isChecked == true }
        val anySelectedFamily = isMultiFamilySplitUi() &&
            familyBuckets.any { selectedTargetIdsForBucket(it).isNotEmpty() }
        if (checkedMembers.isEmpty() && !anySelectedFamily) {
            splitStatusText.text = "Select at least one sub-group or person to split with."
            splitStatusText.setTextColor(red)
            return
        }

        if (isMultiFamilySplitUi() && (splitMode == SplitInputMode.EQUAL_FAMILY || splitMode == SplitInputMode.EQUAL_PERSON)) {
            if (splitMode == SplitInputMode.EQUAL_FAMILY) {
                val activeInputs = familyBuckets.mapNotNull { bucket ->
                    val targetIds = selectedTargetIdsForBucket(bucket)
                    if (targetIds.isEmpty()) null else targetIds to 1.0
                }
                val allocated = if (total > 0.0 && activeInputs.isNotEmpty()) {
                    MultiFamilyHelper.allocateFamilyTargetRatioPaise(total, activeInputs)
                } else {
                    emptyMap()
                }
                familyBuckets.forEach { bucket ->
                    val targetIds = selectedTargetIdsForBucket(bucket)
                    if (targetIds.isEmpty()) {
                        splitFamilyCalcLabels[bucket.key]?.text = "Excluded"
                        return@forEach
                    }
                    val famTotal = targetIds.sumOf { allocated[it] ?: 0.0 }
                    val suffix = if (bucket.members.size > 1 && targetIds.size > 1) " · 1:1 inside" else ""
                    splitFamilyCalcLabels[bucket.key]?.text = "₹${formatAmount(famTotal)}$suffix"
                    bucket.members.filter { splitMemberChecks[it.id]?.isChecked == true }.forEach { m ->
                        splitCalcLabels[m.id]?.text = "₹${formatAmount(allocated[m.id] ?: 0.0)}"
                    }
                }
                if (total <= 0.0) {
                    splitStatusText.text = "Enter a total amount greater than zero."
                    splitStatusText.setTextColor(muted)
                } else {
                    splitStatusText.text =
                        "✓ ${activeInputs.size} ${if (activeInputs.size == 1) "sub-group" else "sub-groups"} · ₹${formatAmount(total / activeInputs.size)} per sub-group"
                    splitStatusText.setTextColor(accent)
                }
            } else {
                val allTargets = familyBuckets.flatMap { selectedTargetIdsForBucket(it) }
                val allocated = if (total > 0.0 && allTargets.isNotEmpty()) {
                    allocateEqualTargetPaise(total, allTargets)
                } else {
                    emptyMap()
                }
                familyBuckets.forEach { bucket ->
                    val targetIds = selectedTargetIdsForBucket(bucket)
                    if (targetIds.isEmpty()) {
                        splitFamilyCalcLabels[bucket.key]?.text = "Excluded"
                        return@forEach
                    }
                    val famTotal = targetIds.sumOf { allocated[it] ?: 0.0 }
                    splitFamilyCalcLabels[bucket.key]?.text = "₹${formatAmount(famTotal)}"
                    bucket.members.filter { splitMemberChecks[it.id]?.isChecked == true }.forEach { m ->
                        splitCalcLabels[m.id]?.text = "₹${formatAmount(allocated[m.id] ?: 0.0)}"
                    }
                }
                if (total <= 0.0) {
                    splitStatusText.text = "Enter a total amount greater than zero."
                    splitStatusText.setTextColor(muted)
                } else {
                    splitStatusText.text =
                        "✓ ${allTargets.size} ${if (allTargets.size == 1) "person" else "people"} · ₹${formatAmount(total / allTargets.size)} each"
                    splitStatusText.setTextColor(accent)
                }
            }
            return
        }

        if (splitMode == SplitInputMode.EQUAL_PERSON || splitMode == SplitInputMode.EQUAL_FAMILY) {
            suppressWatcher = true
            try {
                if (total > 0.0) {
                    val shares = allocateEqualPaise(total, checkedMembers)
                    availableMembers.forEach { m ->
                        val amt = shares[m.id]
                        splitShareInputs[m.id]?.setText(if (amt != null) formatEditableNumber(amt) else "")
                        splitCalcLabels[m.id]?.text = if (amt != null) "₹${formatEditableNumber(amt)}" else "—"
                    }
                    val each = total / checkedMembers.size
                    splitStatusText.text =
                        "✓ ${checkedMembers.size} ${if (checkedMembers.size == 1) "person" else "people"} · ₹${formatAmount(each)} each"
                    splitStatusText.setTextColor(accent)
                } else {
                    availableMembers.forEach { m ->
                        splitShareInputs[m.id]?.setText("")
                        splitCalcLabels[m.id]?.text = if (splitMemberChecks[m.id]?.isChecked == true) "₹0" else "—"
                    }
                    splitStatusText.text = "Enter a total amount greater than zero."
                    splitStatusText.setTextColor(muted)
                }
            } finally {
                suppressWatcher = false
            }
            return
        }

        val parsed = linkedMapOf<String, Double>()
        var hasInvalid = false
        checkedMembers.forEach { member ->
            val raw = splitShareInputs[member.id]?.text?.toString()?.trim().orEmpty()
            val value = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                hasInvalid = true; 0.0
            }
            if (value < 0.0) hasInvalid = true
            parsed[member.id] = value.coerceAtLeast(0.0)
        }
        if (isMultiFamilySplitUi() && splitMode == SplitInputMode.PERCENT) {
            // Update family header subtotals for percent mode too
            val pctSumTmp = checkedMembers.sumOf {
                splitShareInputs[it.id]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            }
            if (pctSumTmp >= 0.0) {
                familyBuckets.forEach { bucket ->
                    val sel = bucket.members.filter { splitMemberChecks[it.id]?.isChecked == true }
                    val famAmt = sel.sumOf {
                        val p = splitShareInputs[it.id]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        if (total > 0.0) (total * p) / 100.0 else 0.0
                    }
                    splitFamilyCalcLabels[bucket.key]?.text = if (sel.isEmpty()) "Excluded" else "₹${formatAmount(famAmt)}"
                }
            }
        } else if (isMultiFamilySplitUi() && splitMode == SplitInputMode.AMOUNT) {
            familyBuckets.forEach { bucket ->
                val sel = bucket.members.filter { splitMemberChecks[it.id]?.isChecked == true }
                val famAmt = sel.sumOf {
                    splitShareInputs[it.id]?.text?.toString()?.trim()?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                }
                splitFamilyCalcLabels[bucket.key]?.text = if (sel.isEmpty()) "Excluded" else "₹${formatAmount(famAmt)}"
            }
        }

        if (splitMode == SplitInputMode.PERCENT) {
            val pctSum = parsed.values.sum()
            parsed.forEach { (id, pct) ->
                val share = if (total > 0.0) (total * pct) / 100.0 else 0.0
                splitCalcLabels[id]?.text = "₹${formatAmount(share)}"
            }
            applyPercentStatus(splitStatusText, total, pctSum, hasInvalid)
        } else {
            applyAmountStatus(splitStatusText, total, parsed.values.sum(), hasInvalid)
        }
    }

    private fun applyPercentStatus(statusView: TextView, total: Double, pctSum: Double, hasInvalid: Boolean) {
        when {
            total <= 0.0 -> {
                statusView.text = "Enter a total amount greater than zero."
                statusView.setTextColor(muted)
            }
            hasInvalid -> {
                statusView.text = "Enter valid non-negative percentages."
                statusView.setTextColor(red)
            }
            abs(pctSum - 100.0) <= PERCENT_TOLERANCE -> {
                statusView.text = "✓ Entered ${formatEditableNumber(pctSum)}% matches total (₹${formatAmount(total)})"
                statusView.setTextColor(accent)
            }
            pctSum < 100.0 -> {
                statusView.text =
                    "Entered ${formatEditableNumber(pctSum)}% of 100% · ${formatEditableNumber(100.0 - pctSum)}% remaining"
                statusView.setTextColor(red)
            }
            else -> {
                statusView.text =
                    "Entered ${formatEditableNumber(pctSum)}% of 100% · ${formatEditableNumber(pctSum - 100.0)}% over"
                statusView.setTextColor(red)
            }
        }
    }

    private fun applyAmountStatus(statusView: TextView, total: Double, sum: Double, hasInvalid: Boolean) {
        when {
            total <= 0.0 -> {
                statusView.text = "Enter a total amount greater than zero."
                statusView.setTextColor(muted)
            }
            hasInvalid -> {
                statusView.text = "Enter valid non-negative amounts."
                statusView.setTextColor(red)
            }
            abs(sum - total) <= MATCH_TOLERANCE -> {
                statusView.text = "✓ Entered ₹${formatAmount(sum)} matches total"
                statusView.setTextColor(accent)
            }
            sum < total -> {
                statusView.text =
                    "Entered ₹${formatAmount(sum)} of ₹${formatAmount(total)} · ₹${formatAmount(total - sum)} remaining"
                statusView.setTextColor(red)
            }
            else -> {
                statusView.text =
                    "Entered ₹${formatAmount(sum)} of ₹${formatAmount(total)} · ₹${formatAmount(sum - total)} over"
                statusView.setTextColor(red)
            }
        }
    }

    private fun refreshCategoryAndRightSlot() {
        val cat = selectedCategory
        if (cat.isNullOrBlank()) {
            categoryFieldText.text = "Select"
            categoryFieldText.setTextColor(muted)
            categoryFieldText.typeface = Typeface.DEFAULT
            categoryFieldBox.background = rounded(themePalette.canvas, 14, line)
            noteLabelText.text = "Note (optional)"
            switchToSubcategoryLink.visibility = View.GONE
            noteCol.visibility = View.VISIBLE
            subcategoryCol.visibility = View.GONE
            return
        }
        categoryFieldText.text = cat
        categoryFieldText.setTextColor(ink)
        categoryFieldText.typeface = Typeface.DEFAULT_BOLD
        categoryFieldBox.background = rounded(themePalette.canvas, 14, line)

        val subItems = ExpenseSubcategories.itemsFor(cat)
        if (cat.equals("Other", ignoreCase = true) || subItems.isEmpty()) {
            selectedSubcategory = null
            noteLabelText.text = "Note (optional)"
            switchToSubcategoryLink.visibility = View.GONE
            noteCol.visibility = View.VISIBLE
            subcategoryCol.visibility = View.GONE
        } else if (selectedSubcategory.equals("Other", ignoreCase = true)) {
            noteLabelText.text = "Note"
            switchToSubcategoryLink.visibility = View.VISIBLE
            noteCol.visibility = View.VISIBLE
            subcategoryCol.visibility = View.GONE
        } else {
            noteCol.visibility = View.GONE
            subcategoryCol.visibility = View.VISIBLE
            val matchedItem = ExpenseSubcategories.findItem(cat, selectedSubcategory)
            if (matchedItem != null) {
                subcategoryFieldIcon.setImageDrawable(
                    ExpenseSubcategories.iconDrawable(matchedItem.pathData, accent)
                )
                subcategoryFieldIcon.visibility = View.VISIBLE
                subcategoryFieldText.text = matchedItem.name
                subcategoryFieldText.setTextColor(ink)
                subcategoryFieldText.typeface = Typeface.DEFAULT_BOLD
            } else {
                subcategoryFieldIcon.visibility = View.GONE
                subcategoryFieldText.text = "Select"
                subcategoryFieldText.setTextColor(muted)
                subcategoryFieldText.typeface = Typeface.DEFAULT
            }
        }
    }

    private fun showSubcategoryPopup(category: String) {
        val items = ExpenseSubcategories.itemsFor(category)
        if (items.isEmpty()) return
        lateinit var dialog: AlertDialog

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            label(category, 18f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (!selectedSubcategory.isNullOrBlank()) {
            header.addView(
                TextView(this).apply {
                    text = "Clear"
                    textSize = 12.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(muted)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = rounded(themePalette.surfaceMuted, 10)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        selectedSubcategory = null
                        refreshCategoryAndRightSlot()
                        dialog.dismiss()
                    }
                }
            )
        }
        content.addView(header, margins(bottom = 14))

        val gridScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        gridScroll.addView(
            ExpenseSubcategories.buildIconChipGrid(
                activity = this,
                category = category,
                selectedSubcategory = selectedSubcategory
            ) { picked ->
                selectedSubcategory = picked
                refreshCategoryAndRightSlot()
                dialog.dismiss()
            }
        )
        content.addView(gridScroll, matchWrap())

        dialog = AlertDialog.Builder(this)
            .setView(content)
            .create()
        dialog.window?.setBackgroundDrawable(rounded(themePalette.surface, 22))
        dialog.show()
    }

    private fun saveEntry() {
        if (isSinglePersonGroup) {
            saveSingleExpense(
                expenseType = EXPENSE_TYPE_INDIVIDUAL,
                splitShares = emptyList(),
                overridePayer = availableMembers.firstOrNull()
            )
        } else {
            saveSplitExpense()
        }
    }

    private fun saveSplitExpense() {
        val total = amountInput.text.toString().trim().toDoubleOrNull()
        if (total == null || total <= 0.0) {
            amountInput.error = "Enter a total amount greater than zero"
            return
        }

        val payers = mutableListOf<SplitShare>()
        var payerSum = 0.0
        if (isMultiFamilyPayerUi() && payerMode == PayerInputMode.BY_FAMILY) {
            for (bucket in familyBuckets) {
                if (bucket.key !in visibleFamilyPayerKeys) continue
                val field = splitFamilyPayerInputs[bucket.key] ?: continue
                val raw = field.text.toString().trim()
                val paid = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    field.error = "Enter a valid amount"; return
                }
                if (paid < 0.0) {
                    field.error = "Enter a valid amount"; return
                }
                payerSum += paid
                if (paid > 0.0) {
                    if (bucket.members.isNotEmpty()) {
                        allocateEqualPaise(paid, includedMembersForBucket(bucket)).forEach { (memberId, equalAmt) ->
                            if (equalAmt > 0.0) payers += SplitShare(memberId, equalAmt)
                        }
                    } else if (bucket.family != null) {
                        payers += SplitShare(MultiFamilyHelper.familyTargetId(bucket.family.id), paid)
                    }
                }
            }
        } else {
            for (member in availableMembers) {
                if (member.id !in visiblePayerIds) continue
                val field = splitPayerInputs[member.id] ?: continue
                val raw = field.text.toString().trim()
                val paid = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    field.error = "Enter a valid amount"; return
                }
                if (paid < 0.0) {
                    field.error = "Enter a valid amount"; return
                }
                payerSum += paid
                if (paid > 0.0) payers += SplitShare(member.id, paid)
            }
        }
        if (payers.isEmpty() || abs(payerSum - total) > MATCH_TOLERANCE) {
            updateSplitPayersSummary(total)
            Toast.makeText(
                this,
                "Paid amounts (₹${formatAmount(payerSum)}) must match total (₹${formatAmount(total)}).",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val primaryRealPayer = payers
            .filter { !MultiFamilyHelper.isFamilyTargetId(it.memberId) }
            .maxByOrNull { it.amount }
        val primaryPayer = primaryRealPayer?.let { s -> availableMembers.firstOrNull { it.id == s.memberId } }
            ?: defaultMemberId()?.let { id -> availableMembers.firstOrNull { it.id == id } }
            ?: return

        val checkedMembers = availableMembers.filter { splitMemberChecks[it.id]?.isChecked == true }
        val anySelectedFamily = isMultiFamilySplitUi() &&
            familyBuckets.any { selectedTargetIdsForBucket(it).isNotEmpty() }
        if (checkedMembers.isEmpty() && !anySelectedFamily) {
            splitStatusText.text = "Select at least one sub-group or person to split with."
            splitStatusText.setTextColor(red)
            return
        }

        val shares: List<SplitShare> = when (splitMode) {
            SplitInputMode.EQUAL_FAMILY -> {
                if (isMultiFamilySplitUi()) {
                    val activeFamilies = familyBuckets.mapNotNull { bucket ->
                        val targetIds = selectedTargetIdsForBucket(bucket)
                        if (targetIds.isEmpty()) null else targetIds to 1.0
                    }
                    MultiFamilyHelper.allocateFamilyTargetRatioPaise(total, activeFamilies)
                        .map { (targetId, amt) -> SplitShare(targetId, amt) }
                        .filter { it.amount > 0.0 }
                } else {
                    allocateEqualPaise(total, checkedMembers)
                        .map { (memberId, amt) -> SplitShare(memberId, amt) }
                        .filter { it.amount > 0.0 }
                }
            }
            SplitInputMode.EQUAL_PERSON -> {
                if (isMultiFamilySplitUi()) {
                    val allTargets = familyBuckets.flatMap { selectedTargetIdsForBucket(it) }
                    allocateEqualTargetPaise(total, allTargets)
                        .map { (targetId, amt) -> SplitShare(targetId, amt) }
                        .filter { it.amount > 0.0 }
                } else {
                    allocateEqualPaise(total, checkedMembers)
                        .map { (memberId, amt) -> SplitShare(memberId, amt) }
                        .filter { it.amount > 0.0 }
                }
            }
            SplitInputMode.PERCENT -> {
                val nonZero = mutableListOf<Pair<GroupMember, Double>>()
                var pctSum = 0.0
                for (member in checkedMembers) {
                    val field = splitShareInputs[member.id] ?: continue
                    val raw = field.text.toString().trim()
                    val pct = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                        field.error = "Enter a valid percentage (0–100)"; return
                    }
                    if (pct < 0.0 || pct > 100.0) {
                        field.error = "Enter a valid percentage (0–100)"; return
                    }
                    pctSum += pct
                    if (pct > 0.0) nonZero += member to pct
                }
                if (nonZero.isEmpty() || abs(pctSum - 100.0) > PERCENT_TOLERANCE) {
                    updateSplitSummary(total)
                    Toast.makeText(
                        this,
                        "Percentages (${formatEditableNumber(pctSum)}%) must add up to 100%.",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                allocatePercentPaise(total, nonZero).map { (id, amt) -> SplitShare(id, amt) }
            }
            SplitInputMode.AMOUNT -> {
                val list = mutableListOf<SplitShare>()
                var sum = 0.0
                for (member in checkedMembers) {
                    val field = splitShareInputs[member.id] ?: continue
                    val raw = field.text.toString().trim()
                    val amt = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                        field.error = "Enter a valid amount"; return
                    }
                    if (amt < 0.0) {
                        field.error = "Enter a valid amount"; return
                    }
                    sum += amt
                    if (amt > 0.0) list += SplitShare(member.id, amt)
                }
                if (list.isEmpty() || abs(sum - total) > MATCH_TOLERANCE) {
                    updateSplitSummary(total)
                    Toast.makeText(
                        this,
                        "Shares (₹${formatAmount(sum)}) must match total (₹${formatAmount(total)}).",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                list
            }
        }

        if (shares.isEmpty()) {
            splitStatusText.text = "Enter at least one share greater than zero."
            splitStatusText.setTextColor(red)
            return
        }
        saveSingleExpense(
            expenseType = EXPENSE_TYPE_SPLIT,
            splitShares = shares,
            splitPayers = payers,
            overridePayer = primaryPayer
        )
    }

    private fun saveSingleExpense(
        expenseType: String,
        splitShares: List<SplitShare>,
        splitPayers: List<SplitShare> = emptyList(),
        overridePayer: GroupMember? = null
    ) {
        val amount = amountInput.text.toString().trim().toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            amountInput.error = "Enter an amount greater than zero"
            return
        }
        val payer = overridePayer ?: availableMembers.getOrNull(payerInput.selectedItemPosition) ?: return
        val category = selectedCategory ?: run {
            categoryFieldBox.background = rounded(themePalette.canvas, 14, red)
            Toast.makeText(this, "Please select a category", Toast.LENGTH_SHORT).show()
            return
        }
        val note = noteInput.text.toString().trim()
        val dateStr = if (isEditMode && !dateTimeEdited && initialRawDate != null) {
            initialRawDate!!
        } else {
            ExpenseDateTime.formatForStorage(selectedDateTime)
        }
        val paymentMethodValue = resolveSelectedPaymentMethod()
        val successMsg = if (isEditMode) "Expense updated" else "Expense added"

        val rawMemberNames = buildMap {
            availableMembers.forEach { m -> put(m.id, m.name) }
            availableFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }
        val effectiveNewPayers = if (expenseType == EXPENSE_TYPE_SPLIT && splitPayers.isNotEmpty()) {
            splitPayers
        } else {
            listOf(SplitShare(payer.id, amount))
        }
        val existing = editingExpense
        when {
            isEditSharedMode && existingSharedItems.isNotEmpty() -> {
                val editChanges = ExpenseRowUi.buildEditDiffLines(
                    oldItems = existingSharedItems,
                    newAmount = amount,
                    newCategory = category,
                    newSubcategory = selectedSubcategory,
                    newNote = note,
                    newDate = dateStr,
                    newType = expenseType,
                    newPayers = effectiveNewPayers,
                    newShares = splitShares,
                    rawMemberNames = rawMemberNames,
                    newPaymentMethod = paymentMethodValue
                )
                if (editChanges.isEmpty()) {
                    Toast.makeText(this, "No changes made", Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }
                saveButton.isEnabled = false
                repository.replaceSplitWithExpense(
                    groupId = groupId,
                    existingExpenses = existingSharedItems,
                    paidByMemberId = payer.id,
                    paidByUserUid = ExpenseRowUi.paidByUidFor(currentGroup, payer),
                    amount = amount,
                    category = category,
                    note = note,
                    date = dateStr,
                    subcategory = selectedSubcategory,
                    expenseType = expenseType,
                    splitShares = splitShares,
                    splitPayers = splitPayers,
                    paymentMethod = paymentMethodValue,
                    editChanges = editChanges
                ) { result ->
                    if (isFinishing || isDestroyed) return@replaceSplitWithExpense
                    result.onSuccess {
                        Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Convert shared to single failed", error)
                        Toast.makeText(this, "Couldn't update expense.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            existing != null -> {
                val editChanges = ExpenseRowUi.buildEditDiffLines(
                    oldItems = listOf(existing),
                    newAmount = amount,
                    newCategory = category,
                    newSubcategory = selectedSubcategory,
                    newNote = note,
                    newDate = dateStr,
                    newType = expenseType,
                    newPayers = effectiveNewPayers,
                    newShares = splitShares,
                    rawMemberNames = rawMemberNames,
                    newPaymentMethod = paymentMethodValue
                )
                if (editChanges.isEmpty()) {
                    Toast.makeText(this, "No changes made", Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }
                saveButton.isEnabled = false
                repository.updateExpense(
                    expense = existing.copy(
                        paidByMemberId = payer.id,
                        paidByUserUid = ExpenseRowUi.paidByUidFor(currentGroup, payer),
                        amount = amount,
                        category = category,
                        note = note,
                        date = dateStr,
                        subcategory = selectedSubcategory,
                        expenseType = expenseType,
                        splitShares = splitShares,
                        splitPayers = splitPayers,
                        paymentMethod = paymentMethodValue
                    ),
                    editChanges = editChanges
                ) { result ->
                    if (isFinishing || isDestroyed) return@updateExpense
                    result.onSuccess {
                        Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Update expense failed", error)
                        Toast.makeText(this, "Couldn't update expense.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            else -> {
                saveButton.isEnabled = false
                repository.addExpense(
                    groupId = groupId,
                    paidByMemberId = payer.id,
                    paidByUserUid = ExpenseRowUi.paidByUidFor(currentGroup, payer),
                    amount = amount,
                    category = category,
                    note = note,
                    date = dateStr,
                    subcategory = selectedSubcategory,
                    expenseType = expenseType,
                    splitShares = splitShares,
                    splitPayers = splitPayers,
                    paymentMethod = paymentMethodValue
                ) { result ->
                    if (isFinishing || isDestroyed) return@addExpense
                    result.onSuccess {
                        Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Add expense failed", error)
                        Toast.makeText(this, "Couldn't save expense to Firestore.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun saveSharedExpense() {
        val total = amountInput.text.toString().trim().toDoubleOrNull()
        if (total == null || total <= 0.0) {
            amountInput.error = "Enter a total amount greater than zero"
            return
        }

        val contributions = mutableListOf<FirestoreExpenseRepository.SplitContribution>()
        if (sharedMode == SharedInputMode.PERCENT) {
            val nonZeroMembers = mutableListOf<Pair<GroupMember, Double>>()
            var percentSum = 0.0
            for (member in availableMembers) {
                val field = sharedContributionInputs[member.id] ?: continue
                val raw = field.text.toString().trim()
                val percent = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    field.error = "Enter a valid percentage (0–100)"; return
                }
                if (percent < 0.0 || percent > 100.0) {
                    field.error = "Enter a valid percentage (0–100)"; return
                }
                percentSum += percent
                if (percent > 0.0) nonZeroMembers += member to percent
            }
            if (nonZeroMembers.isEmpty() || abs(percentSum - 100.0) > PERCENT_TOLERANCE) {
                updateSharedSummary(total)
                Toast.makeText(
                    this,
                    "Percentages (${formatEditableNumber(percentSum)}%) must add up to 100%.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            allocatePercentPaise(total, nonZeroMembers).forEach { (memberId, shareAmount) ->
                val member = availableMembers.firstOrNull { it.id == memberId } ?: return@forEach
                if (shareAmount > 0.0) {
                    contributions += FirestoreExpenseRepository.SplitContribution(
                        memberId = member.id,
                        userUid = ExpenseRowUi.paidByUidFor(currentGroup, member),
                        amount = shareAmount
                    )
                }
            }
        } else {
            var sum = 0.0
            for (member in availableMembers) {
                val field = sharedContributionInputs[member.id] ?: continue
                val raw = field.text.toString().trim()
                val amount = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull() ?: run {
                    field.error = "Enter a valid amount"; return
                }
                if (amount < 0.0) {
                    field.error = "Enter a valid amount"; return
                }
                sum += amount
                if (amount > 0.0) {
                    contributions += FirestoreExpenseRepository.SplitContribution(
                        memberId = member.id,
                        userUid = ExpenseRowUi.paidByUidFor(currentGroup, member),
                        amount = amount
                    )
                }
            }
            if (contributions.isEmpty() || abs(sum - total) > MATCH_TOLERANCE) {
                updateSharedSummary(total)
                Toast.makeText(
                    this,
                    "Contributions (₹${formatAmount(sum)}) must match total (₹${formatAmount(total)}).",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
        }

        if (contributions.isEmpty()) {
            sharedStatusText.text = "Enter at least one contribution."
            sharedStatusText.setTextColor(red)
            return
        }

        val category = selectedCategory ?: run {
            categoryFieldBox.background = rounded(themePalette.canvas, 14, red)
            Toast.makeText(this, "Please select a category", Toast.LENGTH_SHORT).show()
            return
        }
        val note = noteInput.text.toString().trim()
        val dateStr = if (isEditMode && !dateTimeEdited && initialRawDate != null) {
            initialRawDate!!
        } else {
            ExpenseDateTime.formatForStorage(selectedDateTime)
        }
        val paymentMethodValue = resolveSelectedPaymentMethod()

        val rawMemberNames = buildMap {
            availableMembers.forEach { m -> put(m.id, m.name) }
            availableFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }
        val newSharedPayers = contributions.map { SplitShare(it.memberId, it.amount) }
        val splitId = editingSplitId
        val singleExisting = editingExpense
        when {
            splitId != null && existingSharedItems.isNotEmpty() -> {
                val editChanges = ExpenseRowUi.buildEditDiffLines(
                    oldItems = existingSharedItems,
                    newAmount = contributions.sumOf { it.amount },
                    newCategory = category,
                    newSubcategory = selectedSubcategory,
                    newNote = note,
                    newDate = dateStr,
                    newType = EXPENSE_TYPE_SHARED,
                    newPayers = newSharedPayers,
                    newShares = emptyList(),
                    rawMemberNames = rawMemberNames,
                    newPaymentMethod = paymentMethodValue
                )
                if (editChanges.isEmpty()) {
                    Toast.makeText(this, "No changes made", Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }
                saveButton.isEnabled = false
                repository.updateSplitExpenses(
                    groupId = groupId,
                    splitId = splitId,
                    existingExpenses = existingSharedItems,
                    contributions = contributions,
                    category = category,
                    note = note,
                    date = dateStr,
                    subcategory = selectedSubcategory,
                    paymentMethod = paymentMethodValue,
                    editChanges = editChanges
                ) { result ->
                    if (isFinishing || isDestroyed) return@updateSplitExpenses
                    result.onSuccess {
                        Toast.makeText(this, "Shared expense updated", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Update shared expense failed", error)
                        Toast.makeText(this, "Couldn't update shared expense.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            singleExisting != null -> {
                val editChanges = ExpenseRowUi.buildEditDiffLines(
                    oldItems = listOf(singleExisting),
                    newAmount = contributions.sumOf { it.amount },
                    newCategory = category,
                    newSubcategory = selectedSubcategory,
                    newNote = note,
                    newDate = dateStr,
                    newType = EXPENSE_TYPE_SHARED,
                    newPayers = newSharedPayers,
                    newShares = emptyList(),
                    rawMemberNames = rawMemberNames,
                    newPaymentMethod = paymentMethodValue
                )
                if (editChanges.isEmpty()) {
                    Toast.makeText(this, "No changes made", Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }
                saveButton.isEnabled = false
                repository.updateSplitExpenses(
                    groupId = groupId,
                    splitId = UUID.randomUUID().toString(),
                    existingExpenses = listOf(singleExisting),
                    contributions = contributions,
                    category = category,
                    note = note,
                    date = dateStr,
                    subcategory = selectedSubcategory,
                    paymentMethod = paymentMethodValue,
                    editChanges = editChanges
                ) { result ->
                    if (isFinishing || isDestroyed) return@updateSplitExpenses
                    result.onSuccess {
                        Toast.makeText(this, "Shared expense updated", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Convert expense to shared failed", error)
                        Toast.makeText(this, "Couldn't update shared expense.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            else -> {
                saveButton.isEnabled = false
                repository.addSplitExpenses(
                    groupId = groupId,
                    contributions = contributions,
                    category = category,
                    note = note,
                    date = dateStr,
                    subcategory = selectedSubcategory,
                    paymentMethod = paymentMethodValue
                ) { result ->
                    if (isFinishing || isDestroyed) return@addSplitExpenses
                    result.onSuccess {
                        Toast.makeText(this, "Shared expense added", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { error ->
                        saveButton.isEnabled = true
                        Log.w("AddExpenseActivity", "Add shared expense failed", error)
                        Toast.makeText(this, "Couldn't save shared expense to Firestore.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun resolveSelectedPaymentMethod(): String? = when (val m = selectedPaymentMethod) {
        null -> null
        "Other" -> customPaymentMethodInput.text.toString().trim().take(40).ifBlank { "Other" }
        else -> m
    }

    private fun createTagWrapLayout(hGap: Int, vGap: Int): ViewGroup = object : ViewGroup(this) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            var lineW = 0
            var lineH = 0
            var totalH = paddingTop + paddingBottom
            var maxW = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                measureChild(child, widthMeasureSpec, heightMeasureSpec)
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (lineW > 0 && maxWidth > 0 && lineW + hGap + cw > maxWidth) {
                    maxW = maxOf(maxW, lineW)
                    totalH += lineH + vGap
                    lineW = cw
                    lineH = ch
                } else {
                    if (lineW > 0) lineW += hGap
                    lineW += cw
                    lineH = maxOf(lineH, ch)
                }
            }
            if (childCount > 0) {
                maxW = maxOf(maxW, lineW)
                totalH += lineH
            }
            setMeasuredDimension(
                resolveSize(maxW + paddingLeft + paddingRight, widthMeasureSpec),
                resolveSize(totalH, heightMeasureSpec)
            )
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val maxWidth = r - l - paddingLeft - paddingRight
            var x = paddingLeft
            var y = paddingTop
            var lineH = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > paddingLeft && maxWidth > 0 && x - paddingLeft + cw > maxWidth) {
                    x = paddingLeft
                    y += lineH + vGap
                    lineH = 0
                }
                child.layout(x, y, x + cw, y + ch)
                x += cw + hGap
                lineH = maxOf(lineH, ch)
            }
        }
    }

    private fun allocateEqualPaise(total: Double, members: List<GroupMember>): LinkedHashMap<String, Double> =
        allocateEqualTargetPaise(total, members.map { it.id })

    private fun allocateEqualTargetPaise(total: Double, targetIds: List<String>): LinkedHashMap<String, Double> {
        val result = linkedMapOf<String, Double>()
        if (targetIds.isEmpty() || total <= 0.0) return result
        val totalPaise = (total * 100.0).roundToLong()
        val base = totalPaise / targetIds.size
        var remainder = totalPaise % targetIds.size
        targetIds.forEach { id ->
            val paise = base + if (remainder > 0L) {
                remainder -= 1L
                1L
            } else {
                0L
            }
            result[id] = paise / 100.0
        }
        return result
    }

    private fun allocatePercentPaise(total: Double, membersWithPercent: List<Pair<GroupMember, Double>>): List<Pair<String, Double>> {
        val totalPaise = (total * 100.0).roundToLong()
        var allocated = 0L
        return membersWithPercent.mapIndexed { index, (member, pct) ->
            val paise = if (index == membersWithPercent.lastIndex) {
                (totalPaise - allocated).coerceAtLeast(0L)
            } else {
                ((total * pct / 100.0) * 100.0).roundToLong()
            }
            allocated += paise
            member.id to (paise / 100.0)
        }
    }

    private fun segmentTab(textValue: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = textValue
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun memberBadge(baseName: String): TextView =
        TextView(this).apply {
            text = baseName.trim().take(1)
                .uppercase(Locale.getDefault()).ifBlank { "?" }
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(green)
            background = rounded(themePalette.primaryLight, 12)
        }

    private fun formatEditableNumber(value: Double): String {
        val rounded = (value * 100.0).roundToLong() / 100.0
        return if (rounded % 1.0 == 0.0) String.format(Locale.US, "%.0f", rounded)
        else String.format(Locale.US, "%.2f", rounded)
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.getDefault(), "%,.2f", amount)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(themePalette.surface, 20, line)
    }

    private fun input(hintText: String, inputTypeValue: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeValue
        isSingleLine = true
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        setPadding(dp(14), dp(12), dp(14), dp(12))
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
