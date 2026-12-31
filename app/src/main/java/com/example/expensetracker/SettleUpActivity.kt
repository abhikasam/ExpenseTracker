package com.example.expensetracker

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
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
            "PhonePe",
            "GPay",
            "CRED",
            "Amazon Pay",
            "Paytm",
            "BHIM UPI",
            "Net Banking",
            "Bank Transfer",
            "Credit Card",
            "Cash",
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
                    normalized.contains("cred") -> {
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

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val greenBg = Color.rgb(231, 240, 234)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)
    private val fieldBg = Color.rgb(247, 249, 247)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(Intent(this, AuthActivity::class.java))
            finish()
            return
        }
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
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        showLoading()
        loadData()
    }

    private fun showLoading() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(canvas)
            addView(label("Loading settlement…", 15f, muted, false))
        }
        setContentView(box)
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
                selectedFromId = defaultSelection(fromOptions)
                selectedToId = defaultSelection(toOptions, avoidId = selectedFromId)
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
        return emptyList()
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
        val scroll = ScrollView(this).apply { clipToPadding = false }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(40))
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                dp(20) + insets.left,
                dp(16) + insets.top,
                dp(20) + insets.right,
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
            background = rounded(greenBg, 16)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            contentDescription = "Back"
            setOnClickListener { finish() }
        })
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(label("Settle up", 22f, ink, true))
        if (groupName.isNotBlank()) {
            titleCol.addView(label(groupName, 13f, muted, false).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }
        topRow.addView(
            titleCol,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        )
        content.addView(topRow, margins(bottom = 18))

        val fromTitle = fromLabel.ifBlank { fromOptions.first().label }
        val toTitle = toLabel.ifBlank { toOptions.first().label }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = rounded(green, 22)
        }
        hero.addView(label("SETTLEMENT", 11f, Color.rgb(200, 220, 207), true))
        hero.addView(
            label("$fromTitle → $toTitle", 19f, Color.WHITE, true).apply {
                setPadding(0, dp(6), 0, dp(4))
            }
        )
        hero.addView(
            label("Records a payment to settle the balance without affecting total spending.", 12.5f, Color.rgb(210, 228, 215), false)
        )
        content.addView(hero, margins(bottom = 14))

        val isFromFixed = !fromMemberId.isNullOrBlank()
        val isToFixed = !toMemberId.isNullOrBlank()

        content.addView(
            buildParticipantCard(
                title = "Paid by",
                subtitle = if (isFromFixed) "Fixed to the member who owes" else "Select the member who paid",
                options = fromOptions,
                isFixed = isFromFixed,
                getSelectedId = { selectedFromId },
                onSelect = { id -> selectedFromId = id }
            ),
            margins(bottom = 12)
        )

        content.addView(
            buildParticipantCard(
                title = "Contribution to (received by)",
                subtitle = if (isToFixed) "Fixed to the member being paid" else "Select the member who received it",
                options = toOptions,
                isFixed = isToFixed,
                getSelectedId = { selectedToId },
                onSelect = { id -> selectedToId = id }
            ),
            margins(bottom = 12)
        )

        val detailsCard = card()
        detailsCard.addView(label("Amount", 12.5f, muted, true), margins(bottom = 6))
        amountInput = EditText(this).apply {
            hint = "0.00"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(fieldBg, 14, line)
            if (suggestedAmount > 0.0) {
                setText(formatEditableAmount(suggestedAmount))
            }
        }
        detailsCard.addView(amountInput, margins(bottom = 14))

        detailsCard.addView(label("Date & time", 12.5f, muted, true), margins(bottom = 6))
        detailsCard.addView(ExpenseDateTime.buildPickerRow(this, selectedDateTime), margins(bottom = 14))

        detailsCard.addView(label("Payment method", 12.5f, muted, true), margins(bottom = 8))
        val methodWrap = createWrapLayout()
        val methodChips = linkedMapOf<String, Pair<LinearLayout, TextView>>()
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
        fun refreshMethodChips() {
            methodChips.forEach { (method, views) ->
                val (chipRow, textLabel) = views
                val selected = method == selectedPaymentMethod
                textLabel.setTextColor(if (selected) green else ink)
                chipRow.background = GradientDrawable().apply {
                    setColor(if (selected) greenBg else fieldBg)
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(if (selected) 2 else 1), if (selected) green else line)
                }
            }
            customMethodInput.visibility = if (selectedPaymentMethod == "Other") View.VISIBLE else View.GONE
        }
        PAYMENT_METHODS.forEach { method ->
            val chipRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(5), dp(12), dp(5))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedPaymentMethod = method
                    refreshMethodChips()
                }
            }
            val badgeView = ImageView(this).apply {
                setImageDrawable(paymentBadgeDrawable(method))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            chipRow.addView(badgeView, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                marginEnd = dp(7)
            })
            val textLabel = label(method, 13f, ink, true)
            chipRow.addView(textLabel)
            methodChips[method] = chipRow to textLabel
            methodWrap.addView(chipRow)
        }
        detailsCard.addView(methodWrap)
        detailsCard.addView(customMethodInput, margins(top = 10))
        refreshMethodChips()
        content.addView(detailsCard, margins(bottom = 18))

        saveButton = Button(this).apply {
            text = "Record settlement"
            isAllCaps = false
            textSize = 15.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { saveSettlement() }
        }
        content.addView(saveButton, margins(bottom = 10))

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun buildParticipantCard(
        title: String,
        subtitle: String,
        options: List<TargetOption>,
        isFixed: Boolean,
        getSelectedId: () -> String?,
        onSelect: (String) -> Unit
    ): LinearLayout {
        val cardView = card()
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(label(title, 15.5f, ink, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (isFixed) {
            head.addView(TextView(this).apply {
                text = "Fixed"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(green)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = rounded(greenBg, 8)
            })
        }
        cardView.addView(head)
        cardView.addView(label(subtitle, 12f, muted, false).apply {
            setPadding(0, dp(3), 0, dp(10))
        })

        val rowViews = mutableListOf<Triple<String, LinearLayout, TextView>>()
        fun refreshSelection() {
            val current = getSelectedId()
            rowViews.forEach { (id, row, radio) ->
                val selected = id == current
                row.background = rounded(
                    if (selected) greenBg else Color.rgb(245, 248, 246),
                    13,
                    if (selected) green else line
                )
                radio.text = if (selected) "✓" else ""
                radio.background = rounded(
                    if (selected) green else Color.WHITE,
                    12,
                    if (selected) null else Color.rgb(190, 202, 195)
                )
            }
        }

        options.forEachIndexed { idx, opt ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(10), dp(11), dp(10))
            }
            val badge = TextView(this).apply {
                text = if (opt.isFamily) "F" else opt.label.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "?" }
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(green)
                background = rounded(Color.WHITE, 11, line)
            }
            row.addView(badge, LinearLayout.LayoutParams(dp(34), dp(34)))

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), 0, dp(8), 0)
            }
            col.addView(label(opt.label, 14f, ink, true))
            if (!opt.subtitle.isNullOrBlank()) {
                col.addView(label(opt.subtitle, 11.5f, muted, false))
            }
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val radio = TextView(this).apply {
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }
            if (!isFixed) {
                row.addView(radio, LinearLayout.LayoutParams(dp(22), dp(22)))
                row.isClickable = true
                row.isFocusable = true
                row.setOnClickListener {
                    onSelect(opt.id)
                    refreshSelection()
                }
            } else {
                radio.visibility = View.GONE
            }
            rowViews += Triple(opt.id, row, radio)
            cardView.addView(row, margins(bottom = if (idx == options.lastIndex) 0 else 6))
        }
        if (!isFixed) {
            refreshSelection()
        } else {
            rowViews.firstOrNull()?.second?.background = rounded(greenBg, 13, Color.rgb(203, 224, 211))
        }
        return cardView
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

    private fun createWrapLayout(): ViewGroup {
        val hGap = dp(8)
        val vGap = dp(8)
        return object : ViewGroup(this) {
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
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(15))
        background = rounded(Color.WHITE, 18, line)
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
