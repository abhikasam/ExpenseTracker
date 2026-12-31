package com.example.expensetracker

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
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class FamilyDetailsActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "expense_group_id"
        const val EXTRA_GROUP_NAME = "expense_group_name"
        const val EXTRA_FAMILY_KEY = "family_key"
        const val EXTRA_FAMILY_NAME = "family_name"
    }

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId: String = ""
    private var groupName: String = ""
    private var familyKey: String = ""
    private var familyName: String = ""
    private var currentGroup: ExpenseGroup? = null
    private var allMembers: List<GroupMember> = emptyList()
    private var allFamilies: List<GroupFamily> = emptyList()
    private var allExpenses: List<Expense> = emptyList()
    private var activeFilter: ExpenseDateFilter.Filter = ExpenseDateFilter.Filter()
    private lateinit var filterBar: ExpenseDateFilter.FilterBarController

    private lateinit var titleText: TextView
    private lateinit var subtitleText: TextView
    private lateinit var heroPeriodText: TextView
    private lateinit var heroPaidText: TextView
    private lateinit var heroShareText: TextView
    private lateinit var heroNetText: TextView
    private lateinit var heroStatCountValue: TextView
    private lateinit var heroStatMembersValue: TextView
    private lateinit var heroStatAvgValue: TextView
    private lateinit var activityIconButton: ImageView
    private lateinit var membersCard: LinearLayout
    private lateinit var membersContainer: LinearLayout
    private lateinit var balancesCard: LinearLayout
    private lateinit var balancesContainer: LinearLayout
    private lateinit var categoryBreakdown: LinearLayout
    private lateinit var txHeadingText: TextView
    private lateinit var txContainer: LinearLayout
    private var currentSubGroupExpenses: List<Expense> = emptyList()
    private val exportExecutor = Executors.newSingleThreadExecutor()
    private var pendingExportExpenses: List<Expense>? = null
    private val createExcelLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(ExpenseExcelExporter.XLSX_MIME)
    ) { uri ->
        val snapshot = pendingExportExpenses
        pendingExportExpenses = null
        if (uri == null || snapshot == null) return@registerForActivityResult
        writeExcelToUri(uri, snapshot)
    }
    private var screenCreated = false

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val oweRed get() = themePalette.dangerText
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line
    private val canEditMembers: Boolean
        get() = currentGroup?.let {
            !it.isPersonal && it.ownerUid == FirebaseAuth.getInstance().currentUser?.uid
        } == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        familyKey = intent.getStringExtra(EXTRA_FAMILY_KEY).orEmpty()
        familyName = intent.getStringExtra(EXTRA_FAMILY_NAME).orEmpty()
        if (groupId.isBlank() || familyKey.isBlank()) {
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
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || !user.isEmailVerified) {
            startActivity(
                Intent(this, AuthActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            finish()
            return false
        }
        return true
    }

    private fun showLoadingScreen() {
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(canvas)
            addView(label("Loading sub-group details…", 15f, muted, false))
        }
        setContentView(loading)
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
            setPadding(dp(20), dp(8), dp(20), dp(104))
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
                contentDescription = "Back"
                isClickable = true
                isFocusable = true
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        titleText = label(familyName.ifBlank { "Group" }, 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleText = label(groupName, 12f, muted, false).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, 0)
        }
        titleCol.addView(titleText)
        titleCol.addView(subtitleText)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        activityIconButton = ImageView(this).apply {
            setImageDrawable(ExpenseSubcategories.iconDrawable("M12,8V12L15,14M3,12A9,9 0 1,0 5.64,5.64L3,8M3,3V8H8", muted))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(themePalette.surface, 20, line)
            contentDescription = "View expense activity"
            isClickable = true
            isFocusable = true
            visibility = if (ExpenseRowUi.canViewActivity(currentGroup)) View.VISIBLE else View.GONE
            setOnClickListener {
                startActivity(
                    Intent(this@FamilyDetailsActivity, GroupActivityLogActivity::class.java)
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
                setImageDrawable(
                    ExpenseSubcategories.iconDrawable(
                        "M11,3.05V11H18.95A8,8 0 1,1 11,3.05ZM13,3.05A8,8 0 0,1 18.95,9H13Z",
                        accent
                    )
                )
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = rounded(themePalette.surface, 20, line)
                contentDescription = "View spending charts"
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val intent = Intent(this@FamilyDetailsActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FAMILY_KEY, familyKey)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FAMILY_NAME, titleText.text.toString())
                    activeFilter.putIntoIntent(intent)
                    startActivity(intent)
                }
            },
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) }
        )
        topRow.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable("M12,3V15M7,10L12,15L17,10M4,17V19A2,2 0 0,0 6,21H18A2,2 0 0,0 20,19V17", muted))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = rounded(themePalette.surface, 20, line)
                contentDescription = "Download Excel report"
                isClickable = true
                isFocusable = true
                setOnClickListener { promptExcelExport() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40))
        )
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        mainColumn.addView(pinnedHeader)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = HeroCardDrawable(green, themePalette.primaryMid, dp(24).toFloat())
            elevation = dp(4).toFloat()
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroTop.addView(
            label("TOTAL PAID", 10.5f, themePalette.primaryOnDarkMuted, true).apply {
                letterSpacing = 0.08f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        heroPeriodText = label("All time", 11f, Color.WHITE, true).apply {
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = rounded(Color.argb(42, 255, 255, 255), 12)
        }
        heroTop.addView(heroPeriodText)
        hero.addView(heroTop)
        heroPaidText = label("₹0.00", 30f, Color.WHITE, true).apply {
            letterSpacing = -0.02f
            setPadding(0, dp(6), 0, dp(6))
        }
        hero.addView(heroPaidText)
        val heroMetaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroShareText = label("Share: ₹0.00", 12.5f, themePalette.primaryOnDarkMuted, false)
        heroMetaRow.addView(heroShareText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroNetText = label("Settled", 12.5f, Color.WHITE, true)
        heroMetaRow.addView(heroNetText)
        hero.addView(heroMetaRow)

        hero.addView(
            View(this).apply { setBackgroundColor(Color.argb(38, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(14)
                bottomMargin = dp(12)
            }
        )
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val (statCountCol, statCountVal) = buildHeroStat("EXPENSES", "0")
        val (statMembersCol, statMembersVal) = buildHeroStat("MEMBERS", "0")
        val (statAvgCol, statAvgVal) = buildHeroStat("AVG / EXPENSE", "₹0")
        heroStatCountValue = statCountVal
        heroStatMembersValue = statMembersVal
        heroStatAvgValue = statAvgVal
        statsRow.addView(statCountCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(statMembersCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(statAvgCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f))
        hero.addView(statsRow)
        content.addView(hero, margins(bottom = 14))

        val filterContainer = FrameLayout(this)
        filterBar = ExpenseDateFilter.FilterBarController(filterContainer, this) { picked ->
            activeFilter = picked
            renderDetails()
        }
        filterBar.render(activeFilter)
        content.addView(filterContainer, margins(bottom = 16))

        membersCard = card()
        membersCard.addView(
            label("MEMBERS", 10.5f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 12)
        )
        membersContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        membersCard.addView(membersContainer)
        content.addView(membersCard, margins(bottom = 14))

        balancesCard = card()
        balancesCard.addView(
            label("SETTLEMENTS", 10.5f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 10)
        )
        balancesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        balancesCard.addView(balancesContainer)
        content.addView(balancesCard, margins(bottom = 16))

        // Spending by category card with Charts link
        val breakdownCard = card().apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Open category pie charts"
            setOnClickListener {
                startActivity(
                    Intent(this@FamilyDetailsActivity, CategoryBreakdownActivity::class.java)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(CategoryBreakdownActivity.EXTRA_GROUP_NAME, groupName)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FAMILY_KEY, familyKey)
                        .putExtra(CategoryBreakdownActivity.EXTRA_FAMILY_NAME, titleText.text.toString())
                        .let { activeFilter.putIntoIntent(it) }
                )
            }
        }
        val breakdownHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        breakdownHeading.addView(
            label("SPENDING BY CATEGORY", 10.5f, muted, true).apply { letterSpacing = 0.08f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val chartsPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(8), dp(5))
            background = rounded(themePalette.primaryLight, 12, themePalette.primaryBorder)
            addView(label("Charts", 11.5f, accent, true))
            addView(
                ImageView(this@FamilyDetailsActivity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable("M9,6L15,12L9,18", accent))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginStart = dp(2) }
            )
        }
        breakdownHeading.addView(chartsPill)
        breakdownCard.addView(breakdownHeading)
        categoryBreakdown = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        breakdownCard.addView(categoryBreakdown)
        content.addView(breakdownCard, margins(bottom = 20))

        val txHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        txHeadingText = label("EXPENSES", 10.5f, muted, true).apply {
            letterSpacing = 0.08f
        }
        txHeaderRow.addView(txHeadingText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        txHeaderRow.addView(
            TextView(this).apply {
                text = "See all"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setPadding(dp(11), dp(5), dp(11), dp(5))
                background = rounded(themePalette.primaryLight, 14, themePalette.primaryBorder)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val intent = Intent(this@FamilyDetailsActivity, AllExpensesActivity::class.java)
                        .putExtra(AllExpensesActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(AllExpensesActivity.EXTRA_GROUP_NAME, groupName)
                        .putExtra(AllExpensesActivity.EXTRA_FAMILY_KEY, familyKey)
                        .putExtra(AllExpensesActivity.EXTRA_FAMILY_NAME, titleText.text.toString())
                    activeFilter.putIntoIntent(intent)
                    startActivity(intent)
                }
            }
        )
        content.addView(txHeaderRow, margins(bottom = 10))
        txContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(txContainer)

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            val targetAlpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
            headerDivider.alpha = targetAlpha
        }
        mainColumn.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(
            mainColumn,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val fabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val fabAddSettlement = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(16), 0)
            background = rounded(themePalette.primaryLight, 26, themePalette.primaryBorder)
            elevation = dp(4).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Add settlement"
            addView(
                ImageView(this@FamilyDetailsActivity).apply {
                    setImageDrawable(
                        ExpenseSubcategories.iconDrawable(
                            "M7,10L3,14L7,18M3,14H15M17,6L21,10L17,14M21,10H9",
                            accent
                        )
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(17), dp(17)).apply { marginEnd = dp(6) }
            )
            addView(label("Add settlement", 13.5f, accent, true).apply { maxLines = 1 })
            setOnClickListener {
                startActivity(
                    Intent(this@FamilyDetailsActivity, SettleUpActivity::class.java)
                        .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
                )
            }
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
            background = rounded(green, 26)
            elevation = dp(6).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = "Add expense"
            addView(
                ImageView(this@FamilyDetailsActivity).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable("M12,5V19M5,12H19", Color.WHITE))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(6) }
            )
            addView(label("Add expense", 13.5f, Color.WHITE, true).apply { maxLines = 1 })
            setOnClickListener {
                startActivity(
                    Intent(this@FamilyDetailsActivity, AddExpenseActivity::class.java)
                        .putExtra(AddExpenseActivity.EXTRA_GROUP_ID, groupId)
                        .putExtra(AddExpenseActivity.EXTRA_GROUP_NAME, groupName)
                )
            }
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
                dp(8),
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
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            label(title, 9.5f, themePalette.primaryOnDarkMuted, true).apply { letterSpacing = 0.07f }
        )
        val value = label(initialValue, 15.5f, Color.WHITE, true).apply {
            setPadding(0, dp(2), 0, 0)
            maxLines = 1
        }
        col.addView(value)
        return col to value
    }

    private fun heroStatDivider(): View = View(this).apply {
        setBackgroundColor(Color.argb(42, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
            marginStart = dp(10)
            marginEnd = dp(10)
        }
    }

    private fun promptExcelExport() {
        val displayCount = ExpenseRowUi.groupExpensesForDisplay(currentSubGroupExpenses).size
        if (displayCount == 0) {
            Toast.makeText(this, "No expenses to download for ${activeFilter.displayLabel()}.", Toast.LENGTH_SHORT).show()
            return
        }
        val txLabel = if (displayCount == 1) "1 expense" else "$displayCount expenses"
        val subName = titleText.text.toString().ifBlank { groupName }
        AlertDialog.Builder(this)
            .setTitle("Download Excel report?")
            .setMessage("Do you want to download $txLabel from $subName (${activeFilter.displayLabel()}) as a formatted Excel (.xlsx) file?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Download") { _, _ -> startExcelExport() }
            .show()
    }

    private fun startExcelExport() {
        val snapshotExpenses = currentSubGroupExpenses.toList()
        val snapshotGroup = currentGroup
        val exportName = titleText.text.toString().ifBlank { groupName }
        val snapshotMembers = allMembers.map { member ->
            val paid = snapshotExpenses.sumOf { exp ->
                exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
            }
            member.copy(contribution = paid)
        }
        val snapshotNames = buildMap {
            allMembers.forEach { m -> put(m.id, ExpenseRowUi.displayMemberName(snapshotGroup, m)) }
            allFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            pendingExportExpenses = snapshotExpenses
            createExcelLauncher.launch(ExpenseExcelExporter.suggestedFileName(exportName))
            return
        }
        Toast.makeText(this, "Preparing Excel report…", Toast.LENGTH_SHORT).show()
        val snapshotFamilies = allFamilies.toList()
        exportExecutor.execute {
            val result = runCatching {
                ExpenseExcelExporter.saveToDownloads(
                    context = applicationContext,
                    group = snapshotGroup,
                    groupName = exportName,
                    members = snapshotMembers,
                    expenses = snapshotExpenses,
                    memberNames = snapshotNames,
                    families = snapshotFamilies
                )
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { exported ->
                    AlertDialog.Builder(this)
                        .setTitle("Excel saved")
                        .setMessage("Saved ${exported.fileName} to Downloads.")
                        .setNegativeButton("Done", null)
                        .setNeutralButton("Share") { _, _ ->
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = ExpenseExcelExporter.XLSX_MIME
                                putExtra(Intent.EXTRA_STREAM, exported.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { startActivity(Intent.createChooser(share, "Share Excel report")) }
                        }
                        .setPositiveButton("Open") { _, _ ->
                            val view = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(exported.uri, ExpenseExcelExporter.XLSX_MIME)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try {
                                startActivity(view)
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(this, "No app found to open Excel files.", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .show()
                }.onFailure { error ->
                    Log.w("FamilyDetails", "Excel export failed", error)
                    Toast.makeText(this, error.localizedMessage ?: "Couldn't create Excel file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun writeExcelToUri(uri: Uri, snapshotExpenses: List<Expense>) {
        val snapshotGroup = currentGroup
        val exportName = titleText.text.toString().ifBlank { groupName }
        val snapshotMembers = allMembers.map { member ->
            val paid = snapshotExpenses.sumOf { exp ->
                exp.resolvedPayers.filter { it.memberId == member.id }.sumOf { it.amount }
            }
            member.copy(contribution = paid)
        }
        val snapshotNames = buildMap {
            allMembers.forEach { m -> put(m.id, ExpenseRowUi.displayMemberName(snapshotGroup, m)) }
            allFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }
        val snapshotFamilies = allFamilies.toList()
        exportExecutor.execute {
            val result = runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    ExpenseExcelExporter.writeToOutputStream(
                        out = out,
                        group = snapshotGroup,
                        groupName = exportName,
                        members = snapshotMembers,
                        expenses = snapshotExpenses,
                        memberNames = snapshotNames,
                        families = snapshotFamilies
                    )
                } ?: error("Couldn't open output stream.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    Toast.makeText(this, "Excel report saved.", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Log.w("FamilyDetails", "Excel export failed", error)
                    Toast.makeText(this, error.localizedMessage ?: "Couldn't save Excel file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun loadDetails() {
        repository.getGroupDetails(groupId) { result ->
            if (isFinishing || isDestroyed) return@getGroupDetails
            result.onSuccess { details ->
                if (details == null) {
                    Toast.makeText(this, "This group no longer exists.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                currentGroup = details.group
                groupName = details.group.name
                allMembers = details.members
                allFamilies = details.families
                allExpenses = details.expenses
                if (!screenCreated) {
                    createScreen()
                    screenCreated = true
                }
                renderDetails()
            }.onFailure { error ->
                Log.w("FamilyDetails", "Could not load sub-group details", error)
                Toast.makeText(this, "Couldn't load sub-group details.", Toast.LENGTH_LONG).show()
                if (!screenCreated) finish()
            }
        }
    }

    private fun renderDetails() {
        val buckets = MultiFamilyHelper.buildFamilyBuckets(allFamilies, allMembers, includeEmptyFamilies = true)
        val bucket = buckets.firstOrNull { it.key == familyKey }
            ?: buckets.firstOrNull { it.name.equals(familyName, ignoreCase = true) }
        if (bucket == null) {
            Toast.makeText(this, "This sub-group no longer exists.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        familyKey = bucket.key
        familyName = bucket.name

        val includedMembers = bucket.members.filter { it.includeInFamilySplit }
        val countText = if (includedMembers.size < bucket.members.size) {
            "${bucket.members.size} members (${includedMembers.size} included)"
        } else {
            "${bucket.members.size} ${if (bucket.members.size == 1) "member" else "members"}"
        }
        titleText.text = bucket.name
        subtitleText.text = listOfNotNull(groupName.ifBlank { null }, countText).joinToString(" · ")

        if (activeFilter.mode != ExpenseDateFilter.Mode.ALL_TIME &&
            activeFilter.mode != ExpenseDateFilter.Mode.THIS_MONTH &&
            activeFilter.mode != ExpenseDateFilter.Mode.CUSTOM_RANGE &&
            ExpenseDateFilter.filterExpenses(allExpenses, activeFilter).isEmpty()
        ) {
            activeFilter = ExpenseDateFilter.Filter()
        }
        filterBar.render(activeFilter, allExpenses)
        val filteredExpenses = ExpenseDateFilter.filterExpenses(allExpenses, activeFilter)
        heroPeriodText.text = activeFilter.displayLabel()

        val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
        val famMemberIds = bucket.members.map { it.id }.toSet()
        val famTargetIds = if (famTargetId != null) famMemberIds + famTargetId else famMemberIds

        val directPaidByMember = mutableMapOf<String, Double>()
        val directShareByMember = mutableMapOf<String, Double>()
        val directSettledPaidByMember = mutableMapOf<String, Double>()
        val directSettledReceivedByMember = mutableMapOf<String, Double>()
        var famLevelPaid = 0.0
        var famLevelShare = 0.0
        var famLevelSettledPaid = 0.0
        var famLevelSettledReceived = 0.0

        filteredExpenses.forEach { exp ->
            if (exp.resolvedType != EXPENSE_TYPE_SPLIT || exp.splitShares.isEmpty()) return@forEach
            if (exp.isSettlement) {
                exp.resolvedPayers.forEach { payer ->
                    when {
                        payer.memberId in famMemberIds ->
                            directSettledPaidByMember[payer.memberId] = (directSettledPaidByMember[payer.memberId] ?: 0.0) + payer.amount
                        famTargetId != null && payer.memberId == famTargetId ->
                            famLevelSettledPaid += payer.amount
                    }
                }
                exp.splitShares.forEach { share ->
                    when {
                        share.memberId in famMemberIds ->
                            directSettledReceivedByMember[share.memberId] = (directSettledReceivedByMember[share.memberId] ?: 0.0) + share.amount
                        famTargetId != null && share.memberId == famTargetId ->
                            famLevelSettledReceived += share.amount
                    }
                }
                return@forEach
            }
            exp.resolvedPayers.forEach { payer ->
                when {
                    payer.memberId in famMemberIds ->
                        directPaidByMember[payer.memberId] = (directPaidByMember[payer.memberId] ?: 0.0) + payer.amount
                    famTargetId != null && payer.memberId == famTargetId ->
                        famLevelPaid += payer.amount
                }
            }
            exp.splitShares.forEach { share ->
                when {
                    share.memberId in famMemberIds ->
                        directShareByMember[share.memberId] = (directShareByMember[share.memberId] ?: 0.0) + share.amount
                    famTargetId != null && share.memberId == famTargetId ->
                        famLevelShare += share.amount
                }
            }
        }

        val totalFamilyPaid = directPaidByMember.values.sum() + famLevelPaid
        val totalFamilyShare = directShareByMember.values.sum() + famLevelShare
        val totalSettledPaid = directSettledPaidByMember.values.sum() + famLevelSettledPaid
        val totalSettledReceived = directSettledReceivedByMember.values.sum() + famLevelSettledReceived
        val familyNet = (totalFamilyPaid - totalFamilyShare) + totalSettledPaid - totalSettledReceived

        heroPaidText.text = "₹${formatAmount(totalFamilyPaid)}"
        heroShareText.text = "Sub-group share: ₹${formatAmount(totalFamilyShare)}"
        heroNetText.text = when {
            familyNet > 0.009 -> "Gets back ₹${formatAmount(familyNet)}"
            familyNet < -0.009 -> "Owes ₹${formatAmount(-familyNet)}"
            else -> "Settled"
        }

        val memberNamesMap = buildMap {
            allMembers.forEach { m -> put(m.id, ExpenseRowUi.displayMemberName(currentGroup, m)) }
            allFamilies.forEach { f -> put(MultiFamilyHelper.familyTargetId(f.id), f.name) }
        }

        // Render member breakdown
        membersContainer.removeAllViews()
        balancesContainer.removeAllViews()

        if (bucket.members.isEmpty()) {
            membersContainer.addView(
                label("No individual members added to ${bucket.name} yet.", 13f, muted, false)
            )
            balancesCard.visibility = View.GONE
        } else {
            val includedCount = includedMembers.size
            val equalFamLevelPaid = if (includedCount > 0) famLevelPaid / includedCount else 0.0
            val equalFamLevelSettledPaid = if (includedCount > 0) famLevelSettledPaid / includedCount else 0.0
            val equalFamLevelSettledReceived = if (includedCount > 0) famLevelSettledReceived / includedCount else 0.0
            val equalOfFamilyShare = if (includedCount > 0) totalFamilyShare / includedCount else 0.0

            val shareNet = linkedMapOf<String, Double>()

            val sortedBucketMembers = ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, bucket.members)
            val cols = 2
            val rows = sortedBucketMembers.chunked(cols)
            rows.forEachIndexed { rowIdx, rowItems ->
                val gridRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (colIdx in 0 until cols) {
                    val member = rowItems.getOrNull(colIdx)
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (colIdx > 0) marginStart = dp(4)
                        if (colIdx < cols - 1) marginEnd = dp(4)
                    }
                    if (member == null) {
                        gridRow.addView(View(this), lp)
                        continue
                    }
                    val shownName = ExpenseRowUi.displayMemberName(currentGroup, member)
                    val isIncluded = member.includeInFamilySplit
                    val paidTotal = (directPaidByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelPaid else 0.0
                    val settledPaid = (directSettledPaidByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelSettledPaid else 0.0
                    val settledReceived = (directSettledReceivedByMember[member.id] ?: 0.0) + if (isIncluded) equalFamLevelSettledReceived else 0.0
                    val expectedShare = if (isIncluded) equalOfFamilyShare else 0.0
                    val shareDelta = if (includedCount > 0) (paidTotal + settledPaid - settledReceived) - expectedShare else 0.0
                    shareNet[member.id] = shareDelta

                    val statusShort = when {
                        includedCount == 0 -> null
                        !isIncluded && shareDelta > 0.009 -> "Gets ₹${formatAmount(shareDelta)}" to accent
                        !isIncluded -> "Excluded" to muted
                        shareDelta > 0.009 -> "Gets ₹${formatAmount(shareDelta)}" to accent
                        shareDelta < -0.009 -> "Owes ₹${formatAmount(-shareDelta)}" to oweRed
                        else -> "Settled" to muted
                    }

                    val tile = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(68)
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        background = rounded(themePalette.surface, 13, line)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            startActivity(
                                Intent(this@FamilyDetailsActivity, MemberDetailsActivity::class.java)
                                    .putExtra(MemberDetailsActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(MemberDetailsActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(MemberDetailsActivity.EXTRA_MEMBER_ID, member.id)
                            )
                        }
                    }
                    val badge = TextView(this).apply {
                        text = shownName.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        setTextColor(if (isIncluded) accent else muted)
                        background = rounded(if (isIncluded) themePalette.primaryLight else themePalette.surfaceMuted, 19)
                        if (canEditMembers) {
                            contentDescription = "Edit $shownName"
                            isClickable = true
                            isFocusable = true
                            setOnClickListener { showEditMemberDialog(member) }
                        }
                    }
                    tile.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(10) })

                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(
                        label(shownName, 13f, ink, true).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                    col.addView(
                        label("₹${formatAmount(paidTotal)}", 12f, if (paidTotal > 0.0) accent else themePalette.subtle, true).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            setPadding(0, dp(1), 0, 0)
                        }
                    )
                    if (statusShort != null) {
                        col.addView(
                            label(statusShort.first, 10f, statusShort.second, true).apply {
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                setPadding(0, dp(1), 0, 0)
                            }
                        )
                    }
                    tile.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    gridRow.addView(tile, lp)
                }
                membersContainer.addView(gridRow, margins(bottom = if (rowIdx < rows.lastIndex) 8 else 0))
            }

            if (includedCount == 0) {
                balancesCard.visibility = View.VISIBLE
                balancesContainer.addView(
                    label(
                        if (canEditMembers) {
                            "Tap a member's avatar to include them in sub-group calculations."
                        } else {
                            "Ask the group owner to include at least one member in sub-group calculations."
                        },
                        12.5f,
                        muted,
                        false
                    )
                )
            } else if (includedCount <= 1 && shareNet.values.none { abs(it) > 0.009 }) {
                balancesCard.visibility = View.GONE
            } else {
                balancesCard.visibility = View.VISIBLE
                val otherFamiliesKey = "__other_families__"
                val settlementBalances = LinkedHashMap(shareNet)
                if (abs(familyNet) > 0.009) {
                    settlementBalances[otherFamiliesKey] = -familyNet
                }
                val settlements = computeTransfers(settlementBalances)
                val sectionBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(themePalette.primaryLight, 12, themePalette.primaryBorder)
                }
                sectionBox.addView(
                    label("SPLIT OF SUB-GROUP SHARE (₹${formatAmount(equalOfFamilyShare)} EACH) · TAP TO SETTLE", 10f, accent, true),
                    margins(bottom = 6)
                )
                if (settlements.isEmpty()) {
                    sectionBox.addView(label("All included members are settled.", 12.5f, muted, false))
                } else {
                    settlements.forEachIndexed { idx, (fromId, toId, amt) ->
                        val fromName = if (fromId == otherFamiliesKey) "Other sub-groups" else (memberNamesMap[fromId] ?: "Unknown")
                        val toName = if (toId == otherFamiliesKey) "other sub-groups" else (memberNamesMap[toId] ?: "Unknown")
                        val verb = if (fromName == "You" || fromId == otherFamiliesKey) "owe" else "owes"
                        val amtColor = if (fromId == otherFamiliesKey) accent else oweRed
                        val lineRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(8), dp(8), dp(8), dp(8))
                            background = rounded(themePalette.surface, 10, themePalette.primaryBorder)
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                val settleIntent = Intent(this@FamilyDetailsActivity, SettleUpActivity::class.java)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_ID, groupId)
                                    .putExtra(SettleUpActivity.EXTRA_GROUP_NAME, groupName)
                                    .putExtra(SettleUpActivity.EXTRA_SUGGESTED_AMOUNT, amt)
                                    .putExtra(SettleUpActivity.EXTRA_FROM_LABEL, fromName)
                                    .putExtra(SettleUpActivity.EXTRA_TO_LABEL, toName)
                                    .putExtra(SettleUpActivity.EXTRA_EXCLUDE_FAMILY_KEY, bucket.key)
                                if (fromId == otherFamiliesKey) {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_FROM_OTHER_FAMILIES, true)
                                } else {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_FROM_MEMBER_ID, fromId)
                                }
                                if (toId == otherFamiliesKey) {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_TO_OTHER_FAMILIES, true)
                                } else {
                                    settleIntent.putExtra(SettleUpActivity.EXTRA_TO_MEMBER_ID, toId)
                                }
                                startActivity(settleIntent)
                            }
                        }
                        lineRow.addView(
                            label("$fromName $verb $toName", 13f, ink, false),
                            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        )
                        lineRow.addView(label("₹${formatAmount(amt)}", 13f, amtColor, true))
                        lineRow.addView(label(" ›", 14f, accent, true))
                        sectionBox.addView(lineRow, margins(bottom = if (idx == settlements.lastIndex) 0 else 5))
                    }
                }
                balancesContainer.addView(sectionBox, margins(bottom = if (abs(familyNet) > 0.009) 10 else 0))

                if (abs(familyNet) > 0.009) {
                    val noteBox = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        background = rounded(themePalette.canvas, 12, line)
                    }
                    val noteText = if (familyNet > 0.009) {
                        "Other sub-groups owe ${bucket.name} ₹${formatAmount(familyNet)}. " +
                            "Including that, each included member pays ₹${formatAmount(equalOfFamilyShare)} total."
                    } else {
                        "${bucket.name} owes other sub-groups ₹${formatAmount(-familyNet)}. " +
                            "Each included member's total share is ₹${formatAmount(equalOfFamilyShare)}."
                    }
                    noteBox.addView(label(noteText, 12f, ink, false))
                    balancesContainer.addView(noteBox)
                }
            }
        }

        // Render expenses & category breakdown involving this sub-group
        activityIconButton.visibility = if (ExpenseRowUi.canViewActivity(currentGroup)) View.VISIBLE else View.GONE
        val subGroupRawExpenses = filteredExpenses.filter { exp ->
            exp.paidByMemberId in famTargetIds ||
                exp.resolvedPayers.any { it.memberId in famTargetIds } ||
                exp.splitShares.any { it.memberId in famTargetIds }
        }
        currentSubGroupExpenses = subGroupRawExpenses
        val subGroupNonSettlement = subGroupRawExpenses.filter { !it.isSettlement }
        val nonSettleDisplayCount = ExpenseRowUi.groupExpensesForDisplay(subGroupNonSettlement).size
        heroStatCountValue.text = nonSettleDisplayCount.toString()
        heroStatMembersValue.text = bucket.members.size.toString()
        val avgVal = if (nonSettleDisplayCount > 0) totalFamilyPaid / nonSettleDisplayCount else 0.0
        heroStatAvgValue.text = "₹${formatAmount(avgVal)}"

        categoryBreakdown.removeAllViews()
        val categoryTotals = subGroupNonSettlement
            .groupBy { it.category.ifBlank { "Other" } }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
        val catSum = categoryTotals.sumOf { it.value }
        if (categoryTotals.isEmpty() || catSum <= 0.0) {
            categoryBreakdown.addView(label("No spending in this period yet.", 13f, muted, false))
        } else {
            categoryTotals.forEachIndexed { idx, (category, amt) ->
                val share = (amt / catSum).coerceIn(0.0, 1.0)
                val pct = (share * 100.0).toInt()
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
                    label("$pct%", 11.5f, themePalette.subtle, true).apply {
                        setPadding(0, 0, dp(8), 0)
                    }
                )
                top.addView(label("₹${formatAmount(amt)}", 13f, ink, true))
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
                        background = rounded(if (idx == 0) accent else themePalette.sharedBar, 4)
                    },
                    LinearLayout.LayoutParams(0, dp(7), filledWeight)
                )
                if (emptyWeight > 0.001f) {
                    track.addView(View(this), LinearLayout.LayoutParams(0, dp(7), emptyWeight))
                }
                item.addView(track, margins(top = 7))
                categoryBreakdown.addView(item, margins(bottom = if (idx == categoryTotals.lastIndex) 0 else 13))
            }
        }

        val famTransactions = ExpenseRowUi.groupExpensesForDisplay(subGroupRawExpenses)
        txHeadingText.text = if (famTransactions.size == 1) "EXPENSES (1)" else "EXPENSES (${famTransactions.size})"
        txContainer.removeAllViews()
        if (famTransactions.isEmpty()) {
            val empty = card().apply {
                addView(label("No expenses yet", 15f, ink, true))
                addView(
                    label("Expenses involving ${bucket.name} will appear here.", 13f, muted, false).apply {
                        setPadding(0, dp(4), 0, 0)
                    }
                )
            }
            txContainer.addView(empty)
        } else {
            val showTags = currentGroup?.isPersonal != true &&
                (allMembers.size > 1 || allFamilies.size > 1)
            val familyTagsMap = ExpenseRowUi.buildFamilyNameByTargetId(currentGroup, allMembers, allFamilies)
            famTransactions.forEach { items ->
                val row = ExpenseRowUi.buildTransactionRow(
                    activity = this,
                    items = items,
                    memberNames = memberNamesMap,
                    showMemberTags = showTags,
                    auditSummary = ExpenseRowUi.buildAuditSummaryLine(currentGroup, allMembers, items),
                    targetFamilyNames = familyTagsMap
                ) {
                    ExpenseRowUi.showItemOptions(
                        activity = this,
                        repository = repository,
                        group = currentGroup,
                        groupId = groupId,
                        items = items,
                        memberNames = memberNamesMap,
                        members = allMembers,
                        onChanged = { loadDetails() }
                    )
                }
                txContainer.addView(row, margins(bottom = 9))
            }
        }
    }

    private fun computeTransfers(netById: Map<String, Double>): List<Triple<String, String, Double>> {
        val debtors = netById.filter { it.value < -0.009 }
            .map { it.key to -it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val creditors = netById.filter { it.value > 0.009 }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val transfers = mutableListOf<Triple<String, String, Double>>()
        var di = 0
        var ci = 0
        while (di < debtors.size && ci < creditors.size) {
            val (dId, debt) = debtors[di]
            val (cId, credit) = creditors[ci]
            val amt = minOf(debt, credit)
            if (amt > 0.009) transfers += Triple(dId, cId, amt)
            val newD = debt - amt
            val newC = credit - amt
            if (newD <= 0.009) di++ else debtors[di] = dId to newD
            if (newC <= 0.009) ci++ else creditors[ci] = cId to newC
        }
        return transfers
    }

    private fun showEditMemberDialog(member: GroupMember) {
        if (!canEditMembers) return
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
        val includeCheck = CheckBox(this).apply {
            text = "Include in sub-group calculations"
            textSize = 13.5f
            setTextColor(ink)
            buttonTintList = ColorStateList.valueOf(accent)
            isChecked = member.includeInFamilySplit
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            if (!member.family.isNullOrBlank()) {
                addView(label("Sub-group: ${member.family}", 12f, accent, true), margins(bottom = 8))
            }
            addView(nameInput, margins(bottom = 8))
            if (!isSelf) {
                addView(phoneInput, margins(bottom = 8))
                addView(emailInput, margins(bottom = 8))
            }
            addView(includeCheck, matchWrap())
            addView(
                label(
                    "Uncheck for kids or dependents who shouldn't owe a share inside the sub-group.",
                    11.5f,
                    muted,
                    false
                ).apply { setPadding(dp(32), 0, 0, 0) },
                matchWrap()
            )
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
                val nameExists = allMembers.any {
                    it.id != member.id && it.name.trim().equals(newName, ignoreCase = true)
                }
                val phoneExists = !isSelf && newPhone.isNotBlank() && allMembers.any {
                    it.id != member.id && it.phone?.trim() == newPhone
                }
                val emailExists = !isSelf && newEmail.isNotBlank() && allMembers.any {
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
                            newIncludeInFamilySplit = includeCheck.isChecked
                        ) { result ->
                            if (isFinishing || isDestroyed) return@updateMember
                            result.onSuccess {
                                dialog.dismiss()
                                loadDetails()
                                if (emailChanged && InviteEmailClient.isConfigured(this)) {
                                    Toast.makeText(this, "Person updated. Sending invite email…", Toast.LENGTH_SHORT).show()
                                    InviteEmailClient.sendInvite(
                                        context = this,
                                        to = newEmail,
                                        nickname = newName,
                                        groupName = groupName
                                    ) { sendResult ->
                                        if (isFinishing || isDestroyed) return@sendInvite
                                        sendResult.onSuccess {
                                            Toast.makeText(this, "Invite email sent to $newEmail", Toast.LENGTH_LONG).show()
                                        }.onFailure { err ->
                                            Log.w("FamilyDetails", "Invite email failed", err)
                                            Toast.makeText(this, "Updated, but invite email couldn't be sent.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                } else {
                                    Toast.makeText(this, "Person updated", Toast.LENGTH_SHORT).show()
                                }
                            }.onFailure { error ->
                                saveButton.isEnabled = true
                                Log.w("FamilyDetails", "Could not update member", error)
                                Toast.makeText(this, "Couldn't update this person.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun input(hintText: String, inputTypeValue: Int) = EditText(this).apply {
        hint = hintText
        inputType = inputTypeValue
        textSize = 14f
        setTextColor(ink)
        setHintTextColor(muted)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = rounded(themePalette.canvas, 12, line)
    }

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
            glowPaint.alpha = alpha
            ringPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
            glowPaint.colorFilter = colorFilter
            ringPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.getDefault(), "%,.2f", amount)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(themePalette.surface, 20, line)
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
