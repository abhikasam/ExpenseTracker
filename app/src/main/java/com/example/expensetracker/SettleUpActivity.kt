package com.example.expensetracker

import android.content.Intent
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
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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

class SettleUpActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_GROUP_ID = "group_id"
        const val EXTRA_GROUP_NAME = "group_name"
        const val EXTRA_SUGGESTED_AMOUNT = "suggested_amount"
        const val EXTRA_FROM_LABEL = "from_label"
        const val EXTRA_TO_LABEL = "to_label"
        const val EXTRA_FROM_MEMBER_ID = "from_member_id"
        const val EXTRA_TO_MEMBER_ID = "to_member_id"
        const val EXTRA_FROM_FAMILY_KEY = "from_family_key"
        const val EXTRA_TO_FAMILY_KEY = "to_family_key"
        const val EXTRA_EXCLUDE_FAMILY_KEY = "exclude_family_key"
        const val EXTRA_FROM_OTHER_FAMILIES = "from_other_families"
        const val EXTRA_TO_OTHER_FAMILIES = "to_other_families"

        internal val PAYMENT_METHODS = listOf(
            "Cash",
            "PhonePe",
            "GPay",
            "CRED",
            "Amazon Pay",
            "Paytm",
            "BHIM UPI",
            "Net Banking",
            "Bank Transfer",
            "Credit Card",
            "Other"
        )

        internal fun paymentBadgeDrawable(method: String): Drawable = object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            private val normalized = method.trim().lowercase(Locale.ROOT)

            override fun draw(canvas: Canvas) {
                val b = bounds
                val size = minOf(b.width(), b.height()).toFloat()
                if (size <= 0f) return
                val cx = b.exactCenterX()
                val cy = b.exactCenterY()
                val r = size * 0.48f

                when {
                    normalized.contains("phonepe") -> {
                        fillPaint.color = Color.rgb(95, 37, 159)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        textPaint.color = Color.WHITE
                        textPaint.textSize = size * 0.50f
                        val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                        canvas.drawText("पे", cx, ty, textPaint)
                    }
                    normalized.contains("gpay") || normalized.contains("google pay") -> {
                        fillPaint.color = Color.WHITE
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.rgb(220, 224, 229)
                        strokePaint.strokeWidth = size * 0.04f
                        canvas.drawCircle(cx, cy, r - strokePaint.strokeWidth / 2f, strokePaint)

                        val arcR = size * 0.25f
                        val oval = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
                        strokePaint.strokeWidth = size * 0.11f
                        strokePaint.color = Color.rgb(66, 133, 244)
                        canvas.drawArc(oval, -10f, 80f, false, strokePaint)
                        strokePaint.color = Color.rgb(52, 168, 83)
                        canvas.drawArc(oval, 70f, 95f, false, strokePaint)
                        strokePaint.color = Color.rgb(251, 188, 5)
                        canvas.drawArc(oval, 165f, 70f, false, strokePaint)
                        strokePaint.color = Color.rgb(234, 67, 53)
                        canvas.drawArc(oval, 235f, 85f, false, strokePaint)
                        strokePaint.color = Color.rgb(66, 133, 244)
                        canvas.drawLine(cx, cy, cx + arcR, cy, strokePaint)
                    }
                    normalized.contains("credit") || normalized.contains("card") -> {
                        fillPaint.color = Color.rgb(63, 81, 133)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = size * 0.06f
                        val cardRect = RectF(cx - size * 0.24f, cy - size * 0.16f, cx + size * 0.24f, cy + size * 0.16f)
                        canvas.drawRoundRect(cardRect, size * 0.05f, size * 0.05f, strokePaint)
                        canvas.drawLine(cx - size * 0.24f, cy - size * 0.04f, cx + size * 0.24f, cy - size * 0.04f, strokePaint)
                        canvas.drawLine(cx - size * 0.14f, cy + size * 0.07f, cx - size * 0.02f, cy + size * 0.07f, strokePaint)
                    }
                    normalized == "cred" || Regex("\\bcred\\b").containsMatchIn(normalized) -> {
                        fillPaint.color = Color.rgb(20, 20, 22)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = size * 0.065f
                        val p = android.graphics.Path().apply {
                            moveTo(cx - size * 0.19f, cy - size * 0.21f)
                            lineTo(cx + size * 0.19f, cy - size * 0.21f)
                            lineTo(cx + size * 0.19f, cy + size * 0.06f)
                            lineTo(cx, cy + size * 0.24f)
                            lineTo(cx - size * 0.19f, cy + size * 0.06f)
                            close()
                        }
                        canvas.drawPath(p, strokePaint)
                    }
                    normalized.contains("amazon") -> {
                        fillPaint.color = Color.rgb(35, 47, 62)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        textPaint.color = Color.WHITE
                        textPaint.textSize = size * 0.48f
                        val ty = cy - size * 0.06f - (textPaint.descent() + textPaint.ascent()) / 2f
                        canvas.drawText("a", cx, ty, textPaint)
                        strokePaint.color = Color.rgb(255, 153, 0)
                        strokePaint.strokeWidth = size * 0.07f
                        val smile = RectF(cx - size * 0.24f, cy - size * 0.04f, cx + size * 0.24f, cy + size * 0.26f)
                        canvas.drawArc(smile, 22f, 136f, false, strokePaint)
                    }
                    normalized.contains("paytm") -> {
                        fillPaint.color = Color.rgb(0, 186, 242)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        textPaint.color = Color.rgb(0, 41, 112)
                        textPaint.textSize = size * 0.50f
                        val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                        canvas.drawText("P", cx, ty, textPaint)
                    }
                    normalized.contains("bhim") || normalized.contains("upi") -> {
                        fillPaint.color = Color.rgb(243, 112, 33)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = size * 0.075f
                        val p = android.graphics.Path().apply {
                            moveTo(cx - size * 0.14f, cy - size * 0.20f)
                            lineTo(cx + size * 0.08f, cy)
                            lineTo(cx - size * 0.14f, cy + size * 0.20f)
                            moveTo(cx + size * 0.02f, cy - size * 0.20f)
                            lineTo(cx + size * 0.20f, cy)
                            lineTo(cx + size * 0.02f, cy + size * 0.20f)
                        }
                        canvas.drawPath(p, strokePaint)
                    }
                    normalized.contains("net banking") -> {
                        fillPaint.color = Color.rgb(47, 93, 140)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = size * 0.06f
                        val roof = android.graphics.Path().apply {
                            moveTo(cx - size * 0.22f, cy - size * 0.07f)
                            lineTo(cx, cy - size * 0.23f)
                            lineTo(cx + size * 0.22f, cy - size * 0.07f)
                            close()
                        }
                        canvas.drawPath(roof, strokePaint)
                        canvas.drawLine(cx - size * 0.14f, cy - size * 0.04f, cx - size * 0.14f, cy + size * 0.14f, strokePaint)
                        canvas.drawLine(cx, cy - size * 0.04f, cx, cy + size * 0.14f, strokePaint)
                        canvas.drawLine(cx + size * 0.14f, cy - size * 0.04f, cx + size * 0.14f, cy + size * 0.14f, strokePaint)
                        canvas.drawLine(cx - size * 0.22f, cy + size * 0.19f, cx + size * 0.22f, cy + size * 0.19f, strokePaint)
                    }
                    normalized.contains("bank") -> {
                        fillPaint.color = Color.rgb(52, 108, 96)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = size * 0.065f
                        val arrows = android.graphics.Path().apply {
                            moveTo(cx - size * 0.20f, cy - size * 0.08f)
                            lineTo(cx + size * 0.20f, cy - size * 0.08f)
                            moveTo(cx + size * 0.10f, cy - size * 0.18f)
                            lineTo(cx + size * 0.20f, cy - size * 0.08f)
                            lineTo(cx + size * 0.10f, cy + size * 0.02f)
                            moveTo(cx + size * 0.20f, cy + size * 0.09f)
                            lineTo(cx - size * 0.20f, cy + size * 0.09f)
                            moveTo(cx - size * 0.10f, cy - size * 0.01f)
                            lineTo(cx - size * 0.20f, cy + size * 0.09f)
                            lineTo(cx - size * 0.10f, cy + size * 0.19f)
                        }
                        canvas.drawPath(arrows, strokePaint)
                    }
                    normalized.contains("cash") -> {
                        fillPaint.color = Color.rgb(46, 125, 50)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        textPaint.color = Color.WHITE
                        textPaint.textSize = size * 0.50f
                        val ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                        canvas.drawText("₹", cx, ty, textPaint)
                    }
                    else -> {
                        fillPaint.color = Color.rgb(225, 232, 228)
                        canvas.drawCircle(cx, cy, r, fillPaint)
                        fillPaint.color = Color.rgb(84, 102, 95)
                        val dotR = size * 0.055f
                        canvas.drawCircle(cx - size * 0.17f, cy, dotR, fillPaint)
                        canvas.drawCircle(cx, cy, dotR, fillPaint)
                        canvas.drawCircle(cx + size * 0.17f, cy, dotR, fillPaint)
                    }
                }
            }

            override fun setAlpha(alpha: Int) {
                fillPaint.alpha = alpha
                strokePaint.alpha = alpha
                textPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                fillPaint.colorFilter = colorFilter
                strokePaint.colorFilter = colorFilter
                textPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private data class TargetOption(
        val id: String,
        val label: String,
        val subtitle: String? = null,
        val isFamily: Boolean = false
    )

    private lateinit var repository: FirestoreExpenseRepository
    private var groupId = ""
    private var groupName = ""
    private var suggestedAmount = 0.0
    private var fromLabel = ""
    private var toLabel = ""
    private var fromMemberId: String? = null
    private var toMemberId: String? = null
    private var fromFamilyKey: String? = null
    private var toFamilyKey: String? = null
    private var excludeFamilyKey: String? = null
    private var fromOtherFamilies = false
    private var toOtherFamilies = false
    private val isManualMode: Boolean
        get() = fromMemberId.isNullOrBlank() &&
            toMemberId.isNullOrBlank() &&
            fromFamilyKey.isNullOrBlank() &&
            toFamilyKey.isNullOrBlank() &&
            !fromOtherFamilies &&
            !toOtherFamilies

    private var currentGroup: ExpenseGroup? = null
    private var members: List<GroupMember> = emptyList()
    private var families: List<GroupFamily> = emptyList()
    private var selectedDateTime = ExpenseDateTime.now()

    private var selectedFromId: String? = null
    private var selectedToId: String? = null
    private var selectedPaymentMethod: String? = "PhonePe"
    private var fromOptions: List<TargetOption> = emptyList()
    private var toOptions: List<TargetOption> = emptyList()

    private lateinit var content: LinearLayout
    private lateinit var amountInput: EditText
    private lateinit var customMethodInput: EditText
    private lateinit var saveButton: Button

    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val green get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val greenBg get() = themePalette.primaryLight
    private val canvas get() = themePalette.canvas
    private val line get() = themePalette.line
    private val fieldBg get() = themePalette.canvas

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
        themePalette = AppTheme.load(this)
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        groupName = intent.getStringExtra(EXTRA_GROUP_NAME).orEmpty()
        suggestedAmount = intent.getDoubleExtra(EXTRA_SUGGESTED_AMOUNT, 0.0)
        fromLabel = intent.getStringExtra(EXTRA_FROM_LABEL).orEmpty()
        toLabel = intent.getStringExtra(EXTRA_TO_LABEL).orEmpty()
        fromMemberId = intent.getStringExtra(EXTRA_FROM_MEMBER_ID)?.takeIf { it.isNotBlank() }
        toMemberId = intent.getStringExtra(EXTRA_TO_MEMBER_ID)?.takeIf { it.isNotBlank() }
        fromFamilyKey = intent.getStringExtra(EXTRA_FROM_FAMILY_KEY)?.takeIf { it.isNotBlank() }
        toFamilyKey = intent.getStringExtra(EXTRA_TO_FAMILY_KEY)?.takeIf { it.isNotBlank() }
        excludeFamilyKey = intent.getStringExtra(EXTRA_EXCLUDE_FAMILY_KEY)?.takeIf { it.isNotBlank() }
        fromOtherFamilies = intent.getBooleanExtra(EXTRA_FROM_OTHER_FAMILIES, false)
        toOtherFamilies = intent.getBooleanExtra(EXTRA_TO_OTHER_FAMILIES, false)
        if (groupId.isBlank()) {
            finish()
            return
        }
        repository = FirestoreExpenseRepository(this)
        AppTheme.applySystemBars(this, themePalette)
        showLoading()
        loadData()
    }

    private fun showLoading() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            root.setPadding(
                dp(20) + insets.left,
                dp(20) + insets.top,
                dp(20) + insets.right,
                dp(24) + insets.bottom
            )
            windowInsets
        }
        val block = themePalette.surfaceMuted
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
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(label(if (isManualMode) "Add settlement" else "Settle up", 20f, ink, true))
        titleCol.addView(label(groupName.ifBlank { "Loading…" }, 12f, muted, false))
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topRow, margins(bottom = 18))
        root.addView(
            View(this).apply { background = rounded(greenBg, 22) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(110)).apply { bottomMargin = dp(14) }
        )
        root.addView(
            View(this).apply { background = rounded(themePalette.surface, 18, line) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(148)).apply { bottomMargin = dp(12) }
        )
        root.addView(
            View(this).apply { background = rounded(block, 18) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104))
        )
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun loadData() {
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
                members = details.members
                families = details.families
                if (members.isEmpty()) {
                    Toast.makeText(this, "No members in this group.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@onSuccess
                }
                val buckets = MultiFamilyHelper.buildFamilyBuckets(families, members, includeEmptyFamilies = true)
                fromOptions = buildOptions(
                    fixedMemberId = fromMemberId,
                    familyKey = fromFamilyKey,
                    otherFamilies = fromOtherFamilies,
                    buckets = buckets
                )
                toOptions = buildOptions(
                    fixedMemberId = toMemberId,
                    familyKey = toFamilyKey,
                    otherFamilies = toOtherFamilies,
                    buckets = buckets
                )
                if (isManualMode) {
                    selectedFromId = null
                    selectedToId = null
                } else {
                    selectedFromId = defaultSelection(fromOptions)
                    selectedToId = defaultSelection(toOptions, avoidId = selectedFromId)
                }
                if (isManualMode && fromOptions.size < 2) {
                    Toast.makeText(this, "Add at least 2 members to record a settlement.", Toast.LENGTH_LONG).show()
                    finish()
                    return@onSuccess
                }
                if (fromOptions.isEmpty() || toOptions.isEmpty()) {
                    Toast.makeText(this, "Couldn't resolve settlement participants.", Toast.LENGTH_LONG).show()
                    finish()
                    return@onSuccess
                }
                createScreen()
            }.onFailure { error ->
                Log.w("SettleUpActivity", "Failed to load group", error)
                Toast.makeText(this, "Couldn't load group details.", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    private fun buildOptions(
        fixedMemberId: String?,
        familyKey: String?,
        otherFamilies: Boolean,
        buckets: List<MultiFamilyHelper.FamilyBucket>
    ): List<TargetOption> {
        if (!fixedMemberId.isNullOrBlank()) {
            val member = members.firstOrNull { it.id == fixedMemberId } ?: return emptyList()
            val name = ExpenseRowUi.displayMemberName(currentGroup, member)
            return listOf(TargetOption(id = member.id, label = name, isFamily = false))
        }
        if (otherFamilies) {
            val otherBuckets = buckets.filter { it.key != excludeFamilyKey }
            return buildList {
                otherBuckets.forEach { bucket ->
                    if (bucket.members.isEmpty()) {
                        bucket.family?.let { fam ->
                            add(
                                TargetOption(
                                    id = MultiFamilyHelper.familyTargetId(fam.id),
                                    label = fam.name,
                                    subtitle = "No members added yet",
                                    isFamily = true
                                )
                            )
                        }
                    } else {
                        ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, bucket.members).forEach { m ->
                            add(
                                TargetOption(
                                    id = m.id,
                                    label = ExpenseRowUi.displayMemberName(currentGroup, m),
                                    subtitle = bucket.name,
                                    isFamily = false
                                )
                            )
                        }
                    }
                }
            }
        }
        if (!familyKey.isNullOrBlank()) {
            val bucket = buckets.firstOrNull { it.key == familyKey } ?: return emptyList()
            return buildList {
                if (bucket.members.isEmpty()) {
                    bucket.family?.let { fam ->
                        add(
                            TargetOption(
                                id = MultiFamilyHelper.familyTargetId(fam.id),
                                label = fam.name,
                                subtitle = "No members added yet",
                                isFamily = true
                            )
                        )
                    }
                } else {
                    ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, bucket.members).forEach { m ->
                        add(
                            TargetOption(
                                id = m.id,
                                label = ExpenseRowUi.displayMemberName(currentGroup, m),
                                subtitle = "Member of ${bucket.name}",
                                isFamily = false
                            )
                        )
                    }
                }
            }
        }
        val isMultiFam = currentGroup?.isMultiFamily == true && families.isNotEmpty()
        if (isMultiFam) {
            val orderedBuckets = ExpenseRowUi.sortFamilyBucketsCurrentUserFirst(currentGroup, buckets)
            return buildList {
                orderedBuckets.forEach { bucket ->
                    if (bucket.members.isEmpty()) {
                        bucket.family?.let { fam ->
                            add(
                                TargetOption(
                                    id = MultiFamilyHelper.familyTargetId(fam.id),
                                    label = fam.name,
                                    subtitle = "No members added yet",
                                    isFamily = true
                                )
                            )
                        }
                    } else {
                        ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, bucket.members).forEach { m ->
                            add(
                                TargetOption(
                                    id = m.id,
                                    label = ExpenseRowUi.displayMemberName(currentGroup, m),
                                    subtitle = bucket.name,
                                    isFamily = false
                                )
                            )
                        }
                    }
                }
            }
        }
        return ExpenseRowUi.sortMembersCurrentUserFirst(currentGroup, members).map { m ->
            TargetOption(
                id = m.id,
                label = ExpenseRowUi.displayMemberName(currentGroup, m),
                subtitle = null,
                isFamily = false
            )
        }
    }

    private fun defaultSelection(options: List<TargetOption>, avoidId: String? = null): String? {
        val candidates = options.filter { it.id != avoidId }.ifEmpty { options }
        if (candidates.size == 1) return candidates.first().id
        val currentMember = members.firstOrNull { ExpenseRowUi.isCurrentUser(currentGroup, it) }
        if (currentMember != null && candidates.any { it.id == currentMember.id }) {
            return currentMember.id
        }
        val memberCandidates = candidates.filter { !it.isFamily }
        if (memberCandidates.size == 1 && candidates.none { it.isFamily }) {
            return memberCandidates.first().id
        }
        return candidates.firstOrNull { it.isFamily }?.id ?: candidates.firstOrNull()?.id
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
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(36))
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
                dp(32) + insets.bottom
            )
            windowInsets
        }

        // Edge-to-edge themed top header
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
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(label(if (isManualMode) "Add settlement" else "Settle up", 20f, ink, true).apply {
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (groupName.isNotBlank()) {
            titleCol.addView(label(groupName, 12f, muted, false).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(1), 0, 0)
            })
        }
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerInner.addView(topRow)
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        root.addView(pinnedHeader)

        // Gradient hero card (matches dashboard & group screen)
        val heroFlowText = label("", 20f, Color.WHITE, true).apply {
            letterSpacing = -0.01f
            setPadding(0, dp(6), 0, dp(4))
        }
        fun refreshHeroFlow() {
            val fromTitle = fromOptions.firstOrNull { it.id == selectedFromId }?.label
                ?: if (isManualMode) "Select payer" else fromLabel.ifBlank { fromOptions.first().label }
            val toTitle = toOptions.firstOrNull { it.id == selectedToId }?.label
                ?: if (isManualMode) "receiver" else toLabel.ifBlank { toOptions.first().label }
            heroFlowText.text = "$fromTitle → $toTitle"
        }
        refreshHeroFlow()

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = HeroCardDrawable(green, themePalette.primaryMid, dp(22).toFloat())
            elevation = dp(4).toFloat()
        }
        hero.addView(label("SETTLEMENT", 10.5f, themePalette.primaryOnDarkMuted, true).apply {
            letterSpacing = 0.08f
        })
        hero.addView(heroFlowText)
        hero.addView(
            label("Records a payment to settle the balance without affecting total spending.", 12f, themePalette.primaryOnDarkMuted, false).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
            }
        )
        content.addView(hero, margins(bottom = 14))

        // Settlement details card (matches AddExpenseActivity)
        val detailsCard = card()

        customMethodInput = EditText(this).apply {
            hint = "Enter payment method (optional)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            isSingleLine = true
            textSize = 14.5f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(fieldBg, 14, line)
            visibility = View.GONE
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
            background = rounded(greenBg, 10, themePalette.primaryBorder)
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
                    setColor(if (isSelected) greenBg else themePalette.surface)
                    setStroke(
                        if (isSelected) selectedStrokePx else unselectedStrokePx,
                        if (isSelected) accent else line
                    )
                }
                badge.alpha = if (current == null || isSelected) 1f else 0.72f
            }
            if (!current.isNullOrBlank()) {
                selectedPaymentLabel.text = current
                selectedPaymentLabel.visibility = View.VISIBLE
            } else {
                selectedPaymentLabel.visibility = View.GONE
            }
            customMethodInput.visibility = if (current == "Other") View.VISIBLE else View.GONE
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

        PAYMENT_METHODS.forEachIndexed { idx, method ->
            val badge = FrameLayout(this).apply {
                contentDescription = method
                isClickable = true
                isFocusable = true
                addView(
                    ImageView(this@SettleUpActivity).apply {
                        setImageDrawable(paymentBadgeDrawable(method))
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
                    if (idx < PAYMENT_METHODS.lastIndex) marginEnd = dp(9)
                }
            )
        }

        paymentDividerRow.addView(paymentLeftLine, LinearLayout.LayoutParams(0, dp(1), 1f))
        paymentDividerRow.addView(
            selectedPaymentLabel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        )
        paymentDividerRow.addView(paymentRightLine, LinearLayout.LayoutParams(0, dp(1), 1f))

        detailsCard.addView(paymentScroll, margins(bottom = 10))
        detailsCard.addView(paymentDividerRow, margins(bottom = 12))
        detailsCard.addView(customMethodInput, margins(bottom = 12))
        refreshPaymentStrip()
        if (selectedPaymentMethod != null) {
            paymentScroll.post { scrollToPaymentBadge(selectedPaymentMethod, smooth = false) }
        }

        // Amount + Date & time equal-width row
        val amountDateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val amountCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        amountCol.addView(label("Amount (₹)", 12f, muted, true), margins(bottom = 4))
        amountInput = EditText(this).apply {
            hint = "0.00"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(fieldBg, 14, line)
            if (suggestedAmount > 0.0) {
                setText(formatEditableAmount(suggestedAmount))
            }
        }
        amountCol.addView(amountInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        amountDateRow.addView(
            amountCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) }
        )

        val dateCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dateCol.addView(label("Date & time", 12f, muted, true), margins(bottom = 4))
        dateCol.addView(
            ExpenseDateTime.buildCombinedPickerField(this, selectedDateTime, compact = true),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        amountDateRow.addView(
            dateCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        detailsCard.addView(amountDateRow)
        content.addView(detailsCard, margins(bottom = 12))

        val isFromFixed = !fromMemberId.isNullOrBlank()
        val isToFixed = !toMemberId.isNullOrBlank()

        if (isFromFixed && isToFixed && fromOptions.size == 1 && toOptions.size == 1) {
            val fromOpt = fromOptions.first()
            val toOpt = toOptions.first()
            val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)

            fun compactFixedTile(role: String, opt: TargetOption): LinearLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply {
                    setColor(greenBg)
                    cornerRadius = dp(12).toFloat()
                    setStroke(strokePx, accent)
                }
                addView(
                    label(role, 9.5f, muted, true).apply {
                        letterSpacing = 0.06f
                        gravity = Gravity.CENTER
                    }
                )
                addView(
                    label(opt.label, 14f, accent, true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, dp(3), 0, 0)
                    }
                )
                if (!opt.subtitle.isNullOrBlank()) {
                    addView(
                        label(opt.subtitle.removePrefix("Member of "), 10f, muted, false).apply {
                            gravity = Gravity.CENTER
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                }
            }

            val pairCard = card()
            pairCard.addView(
                label("PARTICIPANTS", 10.5f, muted, true).apply { letterSpacing = 0.08f },
                margins(bottom = 10)
            )

            val pairRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    compactFixedTile("PAID BY", fromOpt),
                    LinearLayout.LayoutParams(0, dp(64), 1f)
                )
                addView(
                    label("→", 18f, muted, true).apply {
                        gravity = Gravity.CENTER
                        setPadding(dp(10), 0, dp(10), 0)
                    }
                )
                addView(
                    compactFixedTile("RECEIVED BY", toOpt),
                    LinearLayout.LayoutParams(0, dp(64), 1f)
                )
            }
            pairCard.addView(pairRow)
            content.addView(pairCard, margins(bottom = 18))
        } else {
            var refreshFromTiles: () -> Unit = {}
            var refreshToTiles: (() -> Unit)? = null

            val (fromCard, fromRefresher) = buildParticipantCard(
                title = "PAID BY",
                subtitle = if (isFromFixed) "Fixed to the member who owes" else "Tap the member who paid",
                options = fromOptions,
                isFixed = isFromFixed,
                getSelectedId = { selectedFromId },
                onSelect = { id ->
                    val prevFrom = selectedFromId
                    selectedFromId = id
                    if (id == selectedToId && !isToFixed) {
                        selectedToId = if (prevFrom != null && toOptions.any { it.id == prevFrom && it.id != id }) {
                            prevFrom
                        } else {
                            toOptions.firstOrNull { it.id != id }?.id
                        }
                        refreshToTiles?.invoke()
                    }
                    refreshHeroFlow()
                }
            )
            refreshFromTiles = fromRefresher
            content.addView(fromCard, margins(bottom = 12))

            val (toCard, toRefresher) = buildParticipantCard(
                title = "RECEIVED BY",
                subtitle = if (isToFixed) "Fixed to the member being paid" else "Tap the member who received it",
                options = toOptions,
                isFixed = isToFixed,
                getSelectedId = { selectedToId },
                onSelect = { id ->
                    val prevTo = selectedToId
                    selectedToId = id
                    if (id == selectedFromId && !isFromFixed) {
                        selectedFromId = if (prevTo != null && fromOptions.any { it.id == prevTo && it.id != id }) {
                            prevTo
                        } else {
                            fromOptions.firstOrNull { it.id != id }?.id
                        }
                        refreshFromTiles()
                    }
                    refreshHeroFlow()
                }
            )
            refreshToTiles = toRefresher
            content.addView(toCard, margins(bottom = 18))
        }

        saveButton = Button(this).apply {
            text = "Record settlement"
            isAllCaps = false
            textSize = 15.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 14)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            elevation = dp(2).toFloat()
            setOnClickListener { saveSettlement() }
        }
        content.addView(
            saveButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                bottomMargin = dp(8)
            }
        )

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun buildParticipantCard(
        title: String,
        subtitle: String,
        options: List<TargetOption>,
        isFixed: Boolean,
        getSelectedId: () -> String?,
        onSelect: (String) -> Unit
    ): Pair<LinearLayout, () -> Unit> {
        val cardView = card()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            label(title, 10.5f, muted, true).apply { letterSpacing = 0.08f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (isFixed) {
            head.addView(TextView(this).apply {
                text = "Fixed"
                textSize = 10.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = rounded(greenBg, 8, themePalette.primaryBorder)
            })
        }
        cardView.addView(head)
        cardView.addView(label(subtitle, 12f, muted, false).apply {
            setPadding(0, dp(3), 0, dp(10))
        })

        val strokePx = (1.5f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val tileViews = mutableListOf<Triple<String, LinearLayout, TextView>>()
        fun refreshSelection() {
            val current = getSelectedId()
            tileViews.forEach { (id, tile, nameText) ->
                val selected = id == current
                tile.background = GradientDrawable().apply {
                    setColor(if (selected) greenBg else fieldBg)
                    cornerRadius = dp(12).toFloat()
                    setStroke(if (selected) strokePx else dp(1), if (selected) accent else line)
                }
                nameText.setTextColor(if (selected) accent else ink)
                nameText.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }

        val cols = 3
        val rows = options.chunked(cols)
        rows.forEachIndexed { rowIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIdx in 0 until cols) {
                val opt = rowItems.getOrNull(colIdx)
                val lp = LinearLayout.LayoutParams(0, dp(56), 1f).apply {
                    if (colIdx > 0) marginStart = dp(3)
                    if (colIdx < cols - 1) marginEnd = dp(3)
                }
                if (opt == null) {
                    row.addView(View(this), lp)
                    continue
                }
                val nameText = label(opt.label, 12.5f, ink, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    addView(nameText, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    if (!opt.subtitle.isNullOrBlank()) {
                        addView(
                            label(opt.subtitle.removePrefix("Member of "), 10f, muted, false).apply {
                                gravity = Gravity.CENTER
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                setPadding(0, dp(1), 0, 0)
                            },
                            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        )
                    }
                    if (!isFixed) {
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            onSelect(opt.id)
                            refreshSelection()
                        }
                    }
                }
                tileViews += Triple(opt.id, tile, nameText)
                row.addView(tile, lp)
            }
            cardView.addView(row, margins(bottom = if (rowIdx < rows.lastIndex) 6 else 0))
        }
        refreshSelection()
        return cardView to ::refreshSelection
    }

    private fun saveSettlement() {
        val amount = amountInput.text.toString().trim().toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            amountInput.error = "Enter an amount greater than zero"
            return
        }
        val fromId = selectedFromId
        val toId = selectedToId
        if (fromId.isNullOrBlank() || toId.isNullOrBlank()) {
            Toast.makeText(this, "Select both participants.", Toast.LENGTH_SHORT).show()
            return
        }
        if (fromId == toId) {
            Toast.makeText(this, "Paid by and received by must be different.", Toast.LENGTH_SHORT).show()
            return
        }
        val anchorMember = members.firstOrNull { it.id == fromId } ?: members.first()
        val paidByUserUid = if (anchorMember.id == fromId) {
            ExpenseRowUi.paidByUidFor(currentGroup, anchorMember)
        } else {
            null
        }
        val fromName = fromOptions.firstOrNull { it.id == fromId }?.label ?: "Member"
        val toName = toOptions.firstOrNull { it.id == toId }?.label ?: "Member"
        val chosenMethod = if (selectedPaymentMethod == "Other") {
            customMethodInput.text.toString().trim().ifBlank { "Other" }
        } else {
            selectedPaymentMethod.orEmpty()
        }
        val note = if (chosenMethod.isNotBlank()) "Paid via $chosenMethod" else "Settlement: $fromName → $toName"
        val dateStr = ExpenseDateTime.formatForStorage(selectedDateTime)

        saveButton.isEnabled = false
        repository.addExpense(
            groupId = groupId,
            paidByMemberId = anchorMember.id,
            paidByUserUid = paidByUserUid,
            amount = amount,
            category = "Other",
            note = note,
            date = dateStr,
            subcategory = "Settlement",
            expenseType = EXPENSE_TYPE_SPLIT,
            splitShares = listOf(SplitShare(toId, amount)),
            splitPayers = listOf(SplitShare(fromId, amount)),
            paymentMethod = chosenMethod.ifBlank { null },
            isSettlement = true
        ) { result ->
            if (isFinishing || isDestroyed) return@addExpense
            result.onSuccess {
                Toast.makeText(this, "Settlement recorded", Toast.LENGTH_SHORT).show()
                finish()
            }.onFailure { error ->
                saveButton.isEnabled = true
                Log.w("SettleUpActivity", "Failed to save settlement", error)
                Toast.makeText(this, "Couldn't save settlement.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun formatEditableAmount(value: Double): String =
        if (value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value)
        else String.format(Locale.US, "%.2f", value)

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

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = rounded(themePalette.surface, 18, line)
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
    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }
}
