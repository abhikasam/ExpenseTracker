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
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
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

    private val splitMemberChecks = linkedMapOf<String, CheckBox>()
    private val splitShareInputs = linkedMapOf<String, EditText>()
    private val splitCalcLabels = linkedMapOf<String, TextView>()
    private val splitFamilyChecks = linkedMapOf<String, CheckBox>()
    private val splitFamilyRatioInputs = linkedMapOf<String, EditText>()
    private val splitFamilyCalcLabels = linkedMapOf<String, TextView>()
    private val splitSelectionByTab = mutableMapOf<SplitSelectionTab, MutableSet<String>>()
    private val splitFamilySelectionByTab = mutableMapOf<SplitSelectionTab, MutableSet<String>>()

    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var titleText: TextView
    private lateinit var cardTitleText: TextView
    private lateinit var cardSubtitleText: TextView
    private lateinit var amountLabelText: TextView
    private lateinit var amountInput: EditText
    private lateinit var categoryInput: Spinner
    private lateinit var subcategorySection: LinearLayout
    private lateinit var subcategoryGridContainer: LinearLayout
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

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val red = Color.rgb(176, 49, 57)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    private val isEditSharedMode: Boolean get() = !editingSplitId.isNullOrBlank()
    private val isEditSingleMode: Boolean get() = !editingExpenseId.isNullOrBlank()
    private val isEditMode: Boolean get() = isEditSharedMode || isEditSingleMode

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        editingExpenseId = intent.getStringExtra(EXTRA_EXPENSE_ID)?.takeIf { it.isNotBlank() }
        editingSplitId = intent.getStringExtra(EXTRA_SPLIT_ID)?.takeIf { it.isNotBlank() }
        if (groupId.isBlank()) {
            finish()
            return
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        showLoadingScreen()
        loadGroupMembers()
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
                    if (details.group.isMultiFamily) {
                        splitMode = SplitInputMode.EQUAL_FAMILY
                    }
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
            textSize = 30f
            setTextColor(green)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(231, 240, 234), 16)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = "Back to group"
            setOnClickListener { finish() }
        })
        val titleStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleText = label(if (isEditMode) "Edit Expense" else "Add Expense", 22f, ink, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleStack.addView(titleText)
        if (groupName.isNotBlank()) {
            titleStack.addView(label(groupName, 13f, muted, false).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        topRow.addView(
            titleStack,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        )
        content.addView(topRow, margins(bottom = 22))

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
        if (isEditMode) {
            val auditItems = if (isEditSharedMode) existingSharedItems else listOfNotNull(editingExpense)
            val auditDetail = ExpenseRowUi.buildAuditDetailText(currentGroup, availableMembers, auditItems)
            if (!auditDetail.isNullOrBlank()) {
                val auditBanner = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(Color.rgb(241, 246, 242), 12, line)
                    addView(label(auditDetail, 12f, muted, false).apply {
                        setLineSpacing(dp(2).toFloat(), 1f)
                    })
                }
                formCard.addView(auditBanner, margins(bottom = 14))
            }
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
        amountLabelText = label("Amount (₹)", 12f, muted, true)
        formCard.addView(amountLabelText, margins(bottom = 4))
        amountInput = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
            if (initialTotal > 0.0) setText(formatEditableNumber(initialTotal))
            addTextChangedListener(amountWatcher)
        }
        formCard.addView(amountInput, margins(bottom = 12))

        selectedSubcategory = initialRef?.subcategory?.takeIf { it.isNotBlank() }
        formCard.addView(label("Category", 12f, muted, true), margins(bottom = 4))
        categoryInput = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@AddExpenseActivity,
                android.R.layout.simple_spinner_dropdown_item,
                expenseCategories
            )
            initialRef?.let {
                setSelection(expenseCategories.indexOf(it.category).coerceAtLeast(0))
            }
            background = rounded(Color.rgb(247, 249, 247), 14, line)
            setPadding(dp(13), dp(3), dp(13), dp(3))
        }
        formCard.addView(categoryInput, margins(bottom = 12))

        subcategorySection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        subcategorySection.addView(label("Sub-category (optional)", 12f, muted, true), margins(bottom = 6))
        subcategoryGridContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        subcategorySection.addView(subcategoryGridContainer, matchWrap())
        formCard.addView(subcategorySection, margins(bottom = 12))

        renderSubcategoryChips(
            expenseCategories.getOrElse(categoryInput.selectedItemPosition) { expenseCategories.first() }
        )
        categoryInput.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val category = expenseCategories.getOrElse(position) { return }
                if (ExpenseSubcategories.findItem(category, selectedSubcategory) == null) {
                    selectedSubcategory = null
                }
                renderSubcategoryChips(category)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        formCard.addView(label("Note (optional)", 12f, muted, true), margins(bottom = 4))
        noteInput = input(
            "What was this for?",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        ).apply {
            initialRef?.let { setText(it.note) }
        }
        formCard.addView(noteInput, margins(bottom = 12))

        selectedDateTime = initialRef?.let { ExpenseDateTime.parseToCalendar(it.date) }
            ?: ExpenseDateTime.now()
        formCard.addView(label("Date & time", 12f, muted, true), margins(bottom = 4))
        formCard.addView(ExpenseDateTime.buildPickerRow(this, selectedDateTime), margins(bottom = 4))
        formCard.addView(
            label("Tap to select a previous date or time.", 11f, muted, false),
            margins(bottom = 12)
        )

        val existingPaymentMethod = initialRef?.paymentMethod?.trim()?.takeIf { it.isNotBlank() }
        val knownPaymentMethods = SettleUpActivity.PAYMENT_METHODS
        val preselectedCustomMethod = if (existingPaymentMethod != null && knownPaymentMethods.none { it.equals(existingPaymentMethod, ignoreCase = true) }) {
            selectedPaymentMethod = "Other"
            existingPaymentMethod
        } else {
            selectedPaymentMethod = knownPaymentMethods.firstOrNull { it.equals(existingPaymentMethod, ignoreCase = true) }
            null
        }
        formCard.addView(label("Payment method (optional)", 12f, muted, true), margins(bottom = 6))
        val paymentWrap = createTagWrapLayout(dp(7), dp(7))
        val paymentChipViews = linkedMapOf<String, Pair<LinearLayout, TextView>>()
        customPaymentMethodInput = input(
            "Enter payment method (optional)",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        ).apply {
            visibility = if (selectedPaymentMethod == "Other") View.VISIBLE else View.GONE
            preselectedCustomMethod?.let { setText(it) }
        }
        fun refreshPaymentChips() {
            paymentChipViews.forEach { (method, views) ->
                val (chipRow, textLabel) = views
                val selected = method == selectedPaymentMethod
                textLabel.setTextColor(if (selected) green else ink)
                chipRow.background = GradientDrawable().apply {
                    setColor(if (selected) Color.rgb(231, 240, 234) else Color.rgb(247, 249, 247))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(if (selected) 2 else 1), if (selected) green else line)
                }
            }
            customPaymentMethodInput.visibility = if (selectedPaymentMethod == "Other") View.VISIBLE else View.GONE
        }
        knownPaymentMethods.forEach { method ->
            val chipRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(5), dp(4), dp(10), dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedPaymentMethod = if (selectedPaymentMethod == method) null else method
                    refreshPaymentChips()
                }
            }
            chipRow.addView(
                ImageView(this).apply {
                    setImageDrawable(SettleUpActivity.paymentBadgeDrawable(method))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(6) }
            )
            val textLabel = label(method, 12f, ink, true)
            chipRow.addView(textLabel)
            paymentChipViews[method] = chipRow to textLabel
            paymentWrap.addView(chipRow)
        }
        formCard.addView(paymentWrap, margins(bottom = 6))
        formCard.addView(customPaymentMethodInput, margins(bottom = 12))
        refreshPaymentChips()

        typeToggleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        typeToggleContainer.addView(label("Expense type", 12f, muted, true), margins(bottom = 5))
        val typeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(Color.rgb(239, 243, 240), 12)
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
            background = rounded(Color.rgb(247, 249, 247), 14, line)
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
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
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
        sharedTotalText = label("Total: ₹0.00", 14f, green, true)
        headerRow.addView(sharedTotalText)
        cardView.addView(headerRow, margins(bottom = 10))

        val modeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(Color.rgb(239, 243, 240), 12)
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
                ExpenseSubcategories.iconDrawable("M12,5V19M5,12H19", green)
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(7), dp(7), dp(7), dp(7))
            background = rounded(Color.rgb(231, 240, 234), 11)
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
        val byFamily = isMultiFamilyPayerUi() && payerMode == PayerInputMode.BY_FAMILY
        val showMemberRemove = visiblePayerIds.size > 1
        availableMembers.forEach { member ->
            val visible = !byFamily && member.id in visiblePayerIds
            splitPayerRows[member.id]?.visibility = if (visible) View.VISIBLE else View.GONE
            splitPayerRemoveBtns[member.id]?.visibility = if (visible && showMemberRemove) View.VISIBLE else View.GONE
        }
        val showFamilyRemove = visibleFamilyPayerKeys.size > 1
        familyBuckets.forEach { bucket ->
            val visible = byFamily && bucket.key in visibleFamilyPayerKeys
            splitFamilyPayerRows[bucket.key]?.visibility = if (visible) View.VISIBLE else View.GONE
            splitFamilyPayerRemoveBtns[bucket.key]?.visibility = if (visible && showFamilyRemove) View.VISIBLE else View.GONE
        }
        val hasRemaining = if (byFamily) {
            familyBuckets.any { it.key !in visibleFamilyPayerKeys }
        } else {
            availableMembers.any { it.id !in visiblePayerIds }
        }
        if (::splitPayersAddBtn.isInitialized) {
            splitPayersAddBtn.visibility = if (hasRemaining) View.VISIBLE else View.GONE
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
            splitPayersHintText.text = if (byFamily) {
                "Split equally among families by default. Each family's share is credited 1:1 to its members."
            } else {
                "Split equally among payers by default. Tap + to add more."
            }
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
        splitPayersTotalText = label("Total: ₹0.00", 13f, green, true)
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
                showAddFamiliesDialog("Add paying family", visibleFamilyPayerKeys) { selected ->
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
        val initialPayers = existingSplitPayersByMember.filter { it.value > 0.0 }.keys
        payersManuallyEdited = initialPayers.isNotEmpty()
        if (initialPayers.isNotEmpty()) {
            visiblePayerIds.addAll(initialPayers)
        } else {
            defaultMemberId()?.let { visiblePayerIds.add(it) }
        }

        visibleFamilyPayerKeys.clear()
        if (isMultiFamilyPayerUi()) {
            familyBuckets.forEach { bucket ->
                val famSum = existingAmountForBucket(bucket, existingSplitPayersByMember)
                if (famSum > 0.009) visibleFamilyPayerKeys.add(bucket.key)
            }
            if (visibleFamilyPayerKeys.isEmpty()) {
                defaultFamilyPayerKey()?.let { visibleFamilyPayerKeys.add(it) }
            }
        }

        splitFamilyPayerRows.clear()
        splitFamilyPayerInputs.clear()
        splitFamilyPayerRemoveBtns.clear()
        splitFamilyPayerCalcLabels.clear()
        if (isMultiFamilyPayerUi()) {
            familyBuckets.forEach { bucket ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(memberBadge(bucket.name), LinearLayout.LayoutParams(dp(38), dp(38)))
                val nameCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, dp(8), 0)
                }
                nameCol.addView(label(bucket.name, 14f, ink, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                val calcLbl = label("", 11f, muted, false)
                splitFamilyPayerCalcLabels[bucket.key] = calcLbl
                nameCol.addView(calcLbl)
                row.addView(nameCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                val field = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                    gravity = Gravity.END
                    val famSum = existingAmountForBucket(bucket, existingSplitPayersByMember)
                    if (famSum > 0.009) setText(formatEditableNumber(famSum))
                    addTextChangedListener(payerWatcher)
                }
                splitFamilyPayerInputs[bucket.key] = field
                row.addView(field, LinearLayout.LayoutParams(dp(108), ViewGroup.LayoutParams.WRAP_CONTENT))
                val removeBtn = removeMemberIconButton("Remove ${bucket.name} from payers") {
                    suppressWatcher = true
                    try {
                        field.setText("")
                        field.error = null
                    } finally {
                        suppressWatcher = false
                    }
                    visibleFamilyPayerKeys.remove(bucket.key)
                    payersManuallyEdited = false
                    refreshSplitPayersVisibility()
                    autoDistributePayersEqual(amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0)
                    updateSummaries()
                }
                splitFamilyPayerRemoveBtns[bucket.key] = removeBtn
                row.addView(removeBtn, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(4) })
                splitFamilyPayerRows[bucket.key] = row
                cardView.addView(row, margins(bottom = 10))
            }
        }

        splitPayerRows.clear()
        splitPayerInputs.clear()
        splitPayerRemoveBtns.clear()
        availableMembers.forEach { member ->
            val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(memberBadge(baseName), LinearLayout.LayoutParams(dp(38), dp(38)))
            val nameCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, dp(8), 0)
            }
            nameCol.addView(label(baseName, 14f, ink, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (isMultiFamilyPayerUi() && !member.family.isNullOrBlank()) {
                nameCol.addView(label(member.family, 11f, muted, false))
            }
            row.addView(nameCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val field = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                gravity = Gravity.END
                existingSplitPayersByMember[member.id]?.takeIf { it > 0.0 }?.let {
                    setText(formatEditableNumber(it))
                }
                addTextChangedListener(payerWatcher)
            }
            splitPayerInputs[member.id] = field
            row.addView(field, LinearLayout.LayoutParams(dp(108), ViewGroup.LayoutParams.WRAP_CONTENT))
            val removeBtn = removeMemberIconButton("Remove $baseName from payers") {
                suppressWatcher = true
                try {
                    field.setText("")
                    field.error = null
                } finally {
                    suppressWatcher = false
                }
                visiblePayerIds.remove(member.id)
                payersManuallyEdited = false
                refreshSplitPayersVisibility()
                autoDistributePayersEqual(amountInput.text.toString().trim().toDoubleOrNull() ?: 0.0)
                updateSummaries()
            }
            splitPayerRemoveBtns[member.id] = removeBtn
            row.addView(removeBtn, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginStart = dp(4) })
            splitPayerRows[member.id] = row
            cardView.addView(row, margins(bottom = 10))
        }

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
        splitTotalText = label("Total: ₹0.00", 14f, green, true)
        headerRow.addView(splitTotalText)
        cardView.addView(headerRow, margins(bottom = 10))

        val isMultiFamilyGroup = currentGroup?.isMultiFamily == true && familyBuckets.isNotEmpty()
        val modeToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(Color.rgb(239, 243, 240), 12)
        }
        if (isMultiFamilyGroup) {
            splitEqualFamilyModeBtn = segmentTab("Equal per\nfamily") { switchSplitMode(SplitInputMode.EQUAL_FAMILY) }.apply {
                textSize = 12f
                minHeight = dp(38)
                maxLines = 2
            }
            splitEqualPersonModeBtn = segmentTab("Equal per\nperson") { switchSplitMode(SplitInputMode.EQUAL_PERSON) }.apply {
                textSize = 12f
                minHeight = dp(38)
                maxLines = 2
            }
            splitUnequalModeBtn = segmentTab("Unequally") {
                if (splitMode != SplitInputMode.AMOUNT && splitMode != SplitInputMode.PERCENT) {
                    switchSplitMode(lastUnequalMode)
                }
            }.apply {
                textSize = 12f
                minHeight = dp(38)
                maxLines = 2
            }
            modeToggle.addView(
                splitEqualFamilyModeBtn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            )
        } else {
            splitEqualFamilyModeBtn = null
            splitEqualPersonModeBtn = segmentTab("Equal") { switchSplitMode(SplitInputMode.EQUAL_PERSON) }
            splitUnequalModeBtn = segmentTab("Unequally") {
                if (splitMode != SplitInputMode.AMOUNT && splitMode != SplitInputMode.PERCENT) {
                    switchSplitMode(lastUnequalMode)
                }
            }
        }
        modeToggle.addView(
            splitEqualPersonModeBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        modeToggle.addView(
            splitUnequalModeBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        )
        cardView.addView(modeToggle, margins(bottom = 8))

        splitUnequalSubToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(Color.rgb(239, 243, 240), 12)
        }
        splitAmountModeBtn = segmentTab("Amount (₹)") { switchSplitMode(SplitInputMode.AMOUNT) }
        splitPercentModeBtn = segmentTab("Percent (%)") { switchSplitMode(SplitInputMode.PERCENT) }
        splitUnequalSubToggle.addView(splitAmountModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        splitUnequalSubToggle.addView(splitPercentModeBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        cardView.addView(splitUnequalSubToggle, margins(bottom = 8))

        splitModeHintText = label("Selected people owe an equal share of the total.", 12f, muted, false)
        cardView.addView(splitModeHintText, margins(bottom = 14))

        splitMemberChecks.clear()
        splitShareInputs.clear()
        splitCalcLabels.clear()
        splitFamilyChecks.clear()
        splitFamilyRatioInputs.clear()
        splitFamilyCalcLabels.clear()
        val hasExistingShares = existingSplitSharesByMember.isNotEmpty()

        if (isMultiFamilyGroup) {
            familyBuckets.forEachIndexed { fIdx, bucket ->
                val famCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(9), dp(10), dp(9))
                    background = rounded(Color.rgb(245, 248, 246), 13, Color.rgb(212, 226, 217))
                }
                val famHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val canSelectBucket = bucket.members.isNotEmpty() || bucket.family != null
                val anyMemberPreChecked = if (!canSelectBucket) {
                    false
                } else if (hasExistingShares) {
                    existingAmountForBucket(bucket, existingSplitSharesByMember) > 0.0
                } else {
                    true
                }
                val famCheck = CheckBox(this).apply {
                    buttonTintList = ColorStateList.valueOf(green)
                    isEnabled = canSelectBucket
                    alpha = if (canSelectBucket) 1f else 0.4f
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
                famHeader.addView(famCheck, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) })

                val famTitleCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), 0, dp(8), 0)
                }
                famTitleCol.addView(label(bucket.name, 14f, ink, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                val famCalc = label("", 11f, green, true)
                splitFamilyCalcLabels[bucket.key] = famCalc
                famTitleCol.addView(famCalc)
                famHeader.addView(famTitleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                val famRatioField = input("1", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                    gravity = Gravity.END
                    setText(formatEditableNumber(bucket.effectiveRatio))
                    addTextChangedListener(watcher)
                }
                splitFamilyRatioInputs[bucket.key] = famRatioField
                famHeader.addView(famRatioField, LinearLayout.LayoutParams(dp(86), ViewGroup.LayoutParams.WRAP_CONTENT))
                famCard.addView(famHeader, margins(bottom = if (bucket.members.isEmpty()) 2 else 6))
                if (bucket.members.isEmpty()) {
                    famCard.addView(label("Included as a family (no individual members yet).", 11.5f, muted, false))
                }

                bucket.members.forEachIndexed { mIdx, member ->
                    val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(18), 0, 0, 0)
                    }
                    val check = CheckBox(this).apply {
                        buttonTintList = ColorStateList.valueOf(green)
                        isChecked = if (hasExistingShares) {
                            (existingSplitSharesByMember[member.id] ?: 0.0) > 0.0
                        } else {
                            true
                        }
                        setOnCheckedChangeListener { _, checked ->
                            if (!suppressWatcher) {
                                if (!checked) {
                                    suppressWatcher = true
                                    try {
                                        splitShareInputs[member.id]?.setText("")
                                        splitShareInputs[member.id]?.error = null
                                    } finally {
                                        suppressWatcher = false
                                    }
                                }
                                suppressWatcher = true
                                try {
                                    splitFamilyChecks[bucket.key]?.isChecked =
                                        bucket.members.any { splitMemberChecks[it.id]?.isChecked == true }
                                } finally {
                                    suppressWatcher = false
                                }
                                updateCurrentTabSelectionFromViews()
                                updateSplitModeUi()
                                updateSummaries()
                            }
                        }
                    }
                    splitMemberChecks[member.id] = check
                    row.addView(check, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(4) })
                    row.addView(memberBadge(baseName), LinearLayout.LayoutParams(dp(30), dp(30)))

                    val nameColumn = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(8), 0, dp(6), 0)
                    }
                    nameColumn.addView(label(baseName, 13.5f, ink, true).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    val calcLabel = label("", 11f, muted, false)
                    splitCalcLabels[member.id] = calcLabel
                    nameColumn.addView(calcLabel)
                    row.addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                    val shareField = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                        gravity = Gravity.END
                        existingSplitSharesByMember[member.id]?.takeIf { it > 0.0 }?.let {
                            setText(formatEditableNumber(it))
                        }
                        addTextChangedListener(watcher)
                    }
                    splitShareInputs[member.id] = shareField
                    row.addView(shareField, LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT))
                    famCard.addView(row, margins(bottom = if (mIdx == bucket.members.lastIndex) 0 else 6))
                }
                cardView.addView(famCard, margins(bottom = if (fIdx == familyBuckets.lastIndex) 14 else 9))
            }
        } else {
            availableMembers.forEachIndexed { index, member ->
                val baseName = ExpenseRowUi.displayMemberName(currentGroup, member)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val check = CheckBox(this).apply {
                    buttonTintList = ColorStateList.valueOf(green)
                    isChecked = if (hasExistingShares) {
                        (existingSplitSharesByMember[member.id] ?: 0.0) > 0.0
                    } else {
                        true
                    }
                    setOnCheckedChangeListener { _, checked ->
                        if (!suppressWatcher) {
                            val field = splitShareInputs[member.id]
                            if (!checked && field != null) {
                                suppressWatcher = true
                                try {
                                    field.setText("")
                                    field.error = null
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
                row.addView(check, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) })
                row.addView(memberBadge(baseName), LinearLayout.LayoutParams(dp(36), dp(36)))

                val nameColumn = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(9), 0, dp(8), 0)
                }
                nameColumn.addView(label(baseName, 14f, ink, true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                val calcLabel = label("", 11f, muted, false).apply { visibility = View.GONE }
                splitCalcLabels[member.id] = calcLabel
                nameColumn.addView(calcLabel)
                row.addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                val shareField = input("0.00", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL).apply {
                    gravity = Gravity.END
                    existingSplitSharesByMember[member.id]?.takeIf { it > 0.0 }?.let {
                        setText(formatEditableNumber(it))
                    }
                    addTextChangedListener(watcher)
                }
                splitShareInputs[member.id] = shareField
                row.addView(shareField, LinearLayout.LayoutParams(dp(106), ViewGroup.LayoutParams.WRAP_CONTENT))
                cardView.addView(row, margins(bottom = if (index == availableMembers.lastIndex) 14 else 10))
            }
        }

        seedSplitSelectionsFromCurrentViews()
        splitStatusText = label("Select members to split among.", 13f, muted, true)
        cardView.addView(splitStatusText, matchWrap())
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
            tab.background = if (active) rounded(green, 9) else null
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
                "Split equally across selected families, and 1:1 among members inside each family."
            SplitInputMode.EQUAL_PERSON -> if (multiFam) {
                "Split equally across all selected people, regardless of family."
            } else {
                "Selected people owe an equal share of the total."
            }
            SplitInputMode.AMOUNT -> "Enter each person's exact share (must match total)."
            SplitInputMode.PERCENT -> "Enter each person's percentage (must add up to 100%)."
        }

        if (multiFam) {
            val showMemberField = isUnequal
            familyBuckets.forEach { bucket ->
                splitFamilyRatioInputs[bucket.key]?.visibility = View.GONE
                splitFamilyCalcLabels[bucket.key]?.visibility = View.VISIBLE
            }
            availableMembers.forEach { member ->
                val checked = splitMemberChecks[member.id]?.isChecked == true
                splitShareInputs[member.id]?.apply {
                    visibility = if (showMemberField) View.VISIBLE else View.GONE
                    isEnabled = checked && showMemberField
                    alpha = if (checked) 1f else 0.45f
                    hint = if (splitMode == SplitInputMode.PERCENT) "0%" else "0.00"
                }
                splitCalcLabels[member.id]?.visibility = if ((checked && !showMemberField) || (checked && splitMode == SplitInputMode.PERCENT)) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            }
        } else {
            availableMembers.forEach { member ->
                val checked = splitMemberChecks[member.id]?.isChecked == true
                val field = splitShareInputs[member.id] ?: return@forEach
                val editable = checked && isUnequal
                field.isEnabled = editable
                field.alpha = if (checked) 1f else 0.45f
                field.hint = if (splitMode == SplitInputMode.PERCENT) "0%" else "0.00"
                splitCalcLabels[member.id]?.visibility =
                    if (splitMode == SplitInputMode.PERCENT && checked) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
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
                    count == 0 -> "Paid as family"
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
            splitStatusText.text = "Select at least one family or person to split with."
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
                        "✓ ${activeInputs.size} ${if (activeInputs.size == 1) "family" else "families"} · ₹${formatAmount(total / activeInputs.size)} per family"
                    splitStatusText.setTextColor(green)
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
                    splitStatusText.setTextColor(green)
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
                    }
                    val each = total / checkedMembers.size
                    splitStatusText.text =
                        "✓ ${checkedMembers.size} ${if (checkedMembers.size == 1) "person" else "people"} · ₹${formatAmount(each)} each"
                    splitStatusText.setTextColor(green)
                } else {
                    availableMembers.forEach { m -> splitShareInputs[m.id]?.setText("") }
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
                statusView.setTextColor(green)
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
                statusView.setTextColor(green)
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

    private fun renderSubcategoryChips(category: String) {
        val items = ExpenseSubcategories.itemsFor(category)
        subcategorySection.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        subcategoryGridContainer.removeAllViews()
        if (items.isEmpty()) return
        subcategoryGridContainer.addView(
            ExpenseSubcategories.buildIconChipGrid(
                activity = this,
                category = category,
                selectedSubcategory = selectedSubcategory
            ) { picked ->
                selectedSubcategory = picked
                renderSubcategoryChips(category)
            },
            matchWrap()
        )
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
            splitStatusText.text = "Select at least one family or person to split with."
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
        val category = categoryInput.selectedItem.toString()
        val note = noteInput.text.toString().trim()
        val dateStr = ExpenseDateTime.formatForStorage(selectedDateTime)
        val paymentMethodValue = resolveSelectedPaymentMethod()
        val successMsg = if (isEditMode) "Expense updated" else "Expense added"
        saveButton.isEnabled = false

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

        val category = categoryInput.selectedItem.toString()
        val note = noteInput.text.toString().trim()
        val dateStr = ExpenseDateTime.formatForStorage(selectedDateTime)
        val paymentMethodValue = resolveSelectedPaymentMethod()
        saveButton.isEnabled = false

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
            background = rounded(Color.rgb(231, 240, 234), 12)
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
