package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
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
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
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
import com.google.firebase.auth.userProfileChangeRequest
import java.net.URL
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private enum class GroupFilter(val label: String) {
        ALL("All"),
        SHARED("Shared"),
        MULTI_FAMILY("Ledger group"),
        PERSONAL("Personal")
    }

    private enum class GroupSort(val label: String) {
        RECENT("Recent"),
        HIGHEST_SPEND("Spend"),
        NAME("Name")
    }

    private enum class SpendPeriod {
        MONTH,
        ALL_TIME
    }

    private data class BadgeStyle(val bgColor: Int, val fgColor: Int)

    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var greetingText: TextView
    private lateinit var profileAvatarText: TextView
    private lateinit var profileAvatarImage: ImageView
    private lateinit var notificationButton: FrameLayout
    private lateinit var notificationBadge: TextView
    private lateinit var heroEyebrowText: TextView
    private lateinit var heroAmountText: TextView
    private lateinit var heroSubtext: TextView
    private lateinit var heroMonthToggle: TextView
    private lateinit var heroAllTimeToggle: TextView
    private lateinit var heroSplitContainer: LinearLayout
    private lateinit var heroPersonalBar: View
    private lateinit var heroSharedBar: View
    private lateinit var heroPersonalLegend: TextView
    private lateinit var heroSharedLegend: TextView
    private lateinit var heroStat1Label: TextView
    private lateinit var heroStat1Value: TextView
    private lateinit var heroStat2Value: TextView
    private lateinit var heroStat3Label: TextView
    private lateinit var heroStat3Value: TextView
    private lateinit var controlsContainer: LinearLayout
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var searchClearButton: ImageView
    private lateinit var filterChipsScroll: HorizontalScrollView
    private lateinit var filterChipsRow: LinearLayout
    private lateinit var groupList: LinearLayout
    private lateinit var fabCreateGroup: LinearLayout

    private val profilePhotoExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var profilePhotoLoad: Future<*>? = null
    private val namePromptPrefs by lazy { getSharedPreferences("expense_tracker_prefs", MODE_PRIVATE) }

    private var allGroups: List<ExpenseGroup> = emptyList()
    private var pendingInvitations: List<ExpenseGroup> = emptyList()
    private var notifications: List<AppNotification> = emptyList()
    private var openInvitationsWhenLoaded = false
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            PushNotificationManager.syncToken(this)
        }
    }
    private var hasLoadedGroups = false
    private var isLoadingGroups = false
    private var lastLoadError: Throwable? = null
    private var activeFilter = GroupFilter.ALL
    private var activeSort = GroupSort.RECENT
    private var activePeriod = SpendPeriod.MONTH
    private var searchQuery = ""

    // Active palette loaded from AppTheme (customizable via profile menu -> App color)
    private lateinit var themePalette: AppThemePalette
    private val ink get() = themePalette.ink
    private val muted get() = themePalette.muted
    private val subtle get() = themePalette.subtle
    private val forest get() = themePalette.primary
    private val accent get() = themePalette.primaryText
    private val forestMid get() = themePalette.primaryMid
    private val forestLight get() = themePalette.primaryLight
    private val canvas get() = themePalette.canvas
    private val surface get() = themePalette.surface
    private val surfaceMuted get() = themePalette.surfaceMuted
    private val line get() = themePalette.line
    private val familyBg get() = themePalette.primaryLight
    private val familyFg get() = themePalette.primaryText
    private val sharedBarColor get() = themePalette.sharedBar
    private val personalBarColor = Color.WHITE
    private val errorBg get() = themePalette.dangerBg
    private val errorBorder get() = themePalette.dangerBorder
    private val errorInk get() = themePalette.dangerText

    private val sharedBadgePalette get() = if (themePalette.isDark) {
        listOf(
            BadgeStyle(themePalette.primaryLight, themePalette.primaryText),
            BadgeStyle(Color.rgb(24, 46, 44), Color.rgb(122, 206, 198)),
            BadgeStyle(themePalette.tagBg, themePalette.tagText),
            BadgeStyle(Color.rgb(36, 46, 26), Color.rgb(174, 206, 126)),
            BadgeStyle(Color.rgb(44, 30, 48), Color.rgb(202, 162, 214))
        )
    } else {
        listOf(
            BadgeStyle(themePalette.primaryLight, themePalette.primary),
            BadgeStyle(Color.rgb(225, 240, 238), Color.rgb(28, 94, 89)),
            BadgeStyle(Color.rgb(245, 237, 225), Color.rgb(122, 83, 32)),
            BadgeStyle(Color.rgb(234, 239, 225), Color.rgb(71, 94, 34)),
            BadgeStyle(Color.rgb(241, 234, 242), Color.rgb(92, 62, 102))
        )
    }

    private fun primaryRipple(alpha: Int = 24): Int =
        Color.argb(alpha, Color.red(forest), Color.green(forest), Color.blue(forest))

    private val indianLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()
    private val monthDisplayFormat by lazy { SimpleDateFormat("MMMM yyyy", Locale.getDefault()) }
    private val shortMonthFormat by lazy { SimpleDateFormat("d MMM", Locale.getDefault()) }
    private val oldMonthFormat by lazy { SimpleDateFormat("MMM ''yy", Locale.getDefault()) }
    private val isoDateFormat by lazy {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    }

    private companion object {
        const val ICON_PERSON = "M12,12A4,4 0 1,1 12,4A4,4 0 0,1 12,12ZM5,20A7,7 0 0,1 19,20"
        const val ICON_USERS = "M9,11A3.5,3.5 0 1,1 9,4A3.5,3.5 0 0,1 9,11ZM3,19.5A6,6 0 0,1 15,19.5M16,6A3,3 0 0,1 18,11.2M17.5,14.5A4.5,4.5 0 0,1 21,19"
        const val ICON_SEARCH = "M11,18A7,7 0 1,1 11,4A7,7 0 0,1 11,18ZM20,20L16.2,16.2"
        const val ICON_CLOSE = "M6,6L18,18M18,6L6,18"
        const val ICON_CHECK = "M5,13L9.5,17.5L19,7"
        const val ICON_LEDGER = "M12,3L21,7.5L12,12L3,7.5ZM3,12.2L12,16.7L21,12.2M3,16.6L12,21.1L21,16.6"
        const val ICON_PLUS = "M12,5V19M5,12H19"
        const val ICON_CHEVRON_RIGHT = "M9,6L15,12L9,18"
        const val ICON_REFRESH = "M20,11A8,8 0 1,0 18.2,17M20,6V11H15"
        const val ICON_SORT = "M4,7H14M4,12H11M4,17H8M18,6V18M15,15L18,18L21,15"
        const val ICON_BELL = "M18,8A6,6 0 0,0 6,8C6,15 3,17 3,17H21S18,15 18,8ZM13.73,21A2,2 0 0,1 10.27,21"
        const val ICON_WALLET = "M4,7A2,2 0 0,1 6,5H18A2,2 0 0,1 20,7V17A2,2 0 0,1 18,19H6A2,2 0 0,1 4,17ZM15,12A1,1 0 1,0 15.01,12"
        const val ICON_ALERT = "M12,4L21,19H3ZM12,10V14M12,16.8H12.01"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        themePalette = AppTheme.load(this)
        repository = FirestoreExpenseRepository(this)
        openInvitationsWhenLoaded = intent.getBooleanExtra(PushNotificationManager.EXTRA_OPEN_INVITATIONS, false)
        AppTheme.applySystemBars(this, themePalette)
        createScreen()
        renderLoadingState()
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                !PushNotificationManager.hasNotificationPermission(this)
            ) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                PushNotificationManager.syncToken(this)
            }
            currentUser.displayName?.trim()?.takeIf { it.isNotBlank() }?.let { name ->
                repository.upsertUserProfile(currentUser.uid, name)
            }
            repository.ensurePersonalGroup(
                ownerUid = currentUser.uid,
                ownerName = currentUser.displayName
            ) { result ->
                if (isFinishing || isDestroyed) return@ensurePersonalGroup
                if (result.isFailure) {
                    Log.w("MainActivity", "Could not ensure Personal group", result.exceptionOrNull())
                }
                refreshGroups()
                maybePromptForDisplayName()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!requireVerifiedSession()) return
        if (::themePalette.isInitialized && AppTheme.syncOrRecreate(this, themePalette.signature)) return
        if (::groupList.isInitialized) {
            updateHeaderIdentity()
            refreshGroups(showSkeletonIfEmpty = !hasLoadedGroups)
        }
    }

    override fun onDestroy() {
        profilePhotoLoad?.cancel(true)
        profilePhotoExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun requireVerifiedSession(): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.isEmailVerified == true) return true
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun signOut() {
        PushNotificationManager.clearTokenForSignOut(this, FirebaseAuth.getInstance().currentUser?.uid)
        FirebaseAuth.getInstance().signOut()
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
    }

    private fun buildGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val prefix = when (hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
        val firstName = FirebaseAuth.getInstance().currentUser
            ?.displayName
            ?.trim()
            ?.substringBefore(' ')
            ?.takeIf { it.isNotBlank() }
        return if (firstName != null) "$prefix, $firstName" else prefix
    }

    private fun buildUserInitial(): String {
        val user = FirebaseAuth.getInstance().currentUser
        val source = user?.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore('@')?.trim().orEmpty()
        return source.take(1).uppercase(Locale.getDefault()).ifBlank { "" }
    }

    private fun updateHeaderIdentity() {
        if (::greetingText.isInitialized) {
            greetingText.text = buildGreeting()
        }
        if (::profileAvatarText.isInitialized && profileAvatarImage.visibility != View.VISIBLE) {
            val initial = buildUserInitial()
            if (initial.isNotBlank()) {
                profileAvatarText.text = initial
                profileAvatarText.visibility = View.VISIBLE
            }
        }
    }

    private fun maybePromptForDisplayName() {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val prefKey = "prompted_name_${user.uid}"
        if (namePromptPrefs.getBoolean(prefKey, false)) return
        val emailPrefix = user.email?.substringBefore('@')?.trim().orEmpty()
        val currentName = user.displayName?.trim().orEmpty()
        val looksDefault = currentName.isBlank() ||
            (emailPrefix.isNotBlank() && currentName.equals(emailPrefix, ignoreCase = true))
        if (!looksDefault) return
        namePromptPrefs.edit().putBoolean(prefKey, true).apply()
        showEditDisplayNameDialog(isOnboarding = true)
    }

    private fun showEditDisplayNameDialog(isOnboarding: Boolean) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(8))
        }
        wrapper.addView(label(if (isOnboarding) "Set your name" else "Edit my name", 20f, ink, true))
        wrapper.addView(
            label(
                "This is your account display name across groups (separate from nicknames others give you).",
                13f,
                muted,
                false
            ),
            margins(top = 6, bottom = 16)
        )
        val nameField = EditText(this).apply {
            hint = "Your name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            isSingleLine = true
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(subtle)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(canvas, 14, line)
            val existing = user.displayName?.trim().orEmpty()
            val emailPrefix = user.email?.substringBefore('@')?.trim().orEmpty()
            if (!isOnboarding && existing.isNotBlank()) {
                setText(existing)
                setSelection(existing.length)
            } else if (existing.isNotBlank() && !existing.equals(emailPrefix, ignoreCase = true)) {
                setText(existing)
                setSelection(existing.length)
            }
        }
        wrapper.addView(nameField, matchWrap())

        val dialog = AlertDialog.Builder(this)
            .setView(wrapper)
            .setNegativeButton(if (isOnboarding) "Skip" else "Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.window?.setBackgroundDrawable(rounded(surface, 22))
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(muted)
            val saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveBtn?.setTextColor(accent)
            saveBtn?.typeface = Typeface.DEFAULT_BOLD
            saveBtn?.setOnClickListener {
                val newName = nameField.text.toString().trim()
                if (newName.isBlank()) {
                    nameField.error = "Enter your name"
                    return@setOnClickListener
                }
                if (newName.length > 80) {
                    nameField.error = "Use 80 characters or fewer"
                    return@setOnClickListener
                }
                saveBtn.isEnabled = false
                user.updateProfile(userProfileChangeRequest { displayName = newName })
                    .addOnSuccessListener {
                        if (isFinishing || isDestroyed) return@addOnSuccessListener
                        repository.upsertUserProfile(user.uid, newName)
                        namePromptPrefs.edit().putBoolean("prompted_name_${user.uid}", true).apply()
                        updateHeaderIdentity()
                        Toast.makeText(this, "Name updated", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    }
                    .addOnFailureListener { error ->
                        if (isFinishing || isDestroyed) return@addOnFailureListener
                        saveBtn.isEnabled = true
                        Log.w("MainActivity", "Failed to update display name", error)
                        Toast.makeText(this, "Couldn't update your name.", Toast.LENGTH_LONG).show()
                    }
            }
        }
        dialog.show()
    }

    private fun loadProfilePhoto(photoUri: Uri) {
        val photoAddress = photoUri.toString()
        if (!photoAddress.startsWith("https://", ignoreCase = true)) return
        profileAvatarImage.tag = photoAddress
        profilePhotoLoad = profilePhotoExecutor.submit {
            val bitmap = runCatching {
                URL(photoAddress).openConnection().apply {
                    connectTimeout = 5_000
                    readTimeout = 5_000
                }.getInputStream().use { stream -> BitmapFactory.decodeStream(stream) }
            }.getOrNull()

            profileAvatarImage.post {
                if (!isFinishing && !isDestroyed &&
                    profileAvatarImage.tag == photoAddress && bitmap != null
                ) {
                    profileAvatarImage.setImageBitmap(bitmap)
                    profileAvatarImage.visibility = View.VISIBLE
                    profileAvatarText.visibility = View.GONE
                }
            }
        }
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

        // Pinned top header
        headerInner.addView(buildHeaderBar())
        pinnedHeader.addView(headerInner)
        pinnedHeader.addView(headerDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        mainColumn.addView(pinnedHeader)

        // Hero summary card
        content.addView(buildHeroCard(), margins(bottom = 20))

        // Search & filter controls container
        controlsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        controlsContainer.addView(buildSearchBar(), margins(bottom = 12))
        filterChipsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        filterChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterChipsScroll.addView(filterChipsRow)
        controlsContainer.addView(filterChipsScroll, margins(bottom = 16))
        content.addView(controlsContainer)

        // Groups container
        groupList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(groupList, matchWrap())

        scroll.addView(content)
        scroll.viewTreeObserver.addOnScrollChangedListener {
            headerDivider.alpha = (scroll.scrollY / dp(16).toFloat()).coerceIn(0f, 1f)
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

        // Pinned Extended FAB
        fabCreateGroup = buildCreateGroupFab()
        val fabParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(54),
            Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(20)
            bottomMargin = dp(20)
        }
        root.addView(fabCreateGroup, fabParams)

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
            (fabCreateGroup.layoutParams as FrameLayout.LayoutParams).apply {
                rightMargin = dp(20) + insets.right
                bottomMargin = dp(20) + insets.bottom
                fabCreateGroup.layoutParams = this
            }
            windowInsets
        }

        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun buildHeaderBar(): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        greetingText = label(buildGreeting(), 13f, muted, false).apply {
            letterSpacing = 0.01f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleStack.addView(greetingText)
        titleStack.addView(
            label("Your groups", 29f, ink, true).apply {
                letterSpacing = -0.025f
                setPadding(0, dp(2), 0, 0)
            }
        )
        header.addView(titleStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val bellIcon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_BELL, ink))
        }
        notificationBadge = TextView(this).apply {
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minWidth = dp(17)
            setPadding(dp(4), 0, dp(4), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(9).toFloat()
                setColor(Color.rgb(210, 56, 66))
                setStroke(dp(1), canvas)
            }
            visibility = View.GONE
        }
        notificationButton = FrameLayout(this).apply {
            contentDescription = "Notifications"
            background = rippleOval(surface, line, primaryRipple(24))
            elevation = dp(1).toFloat()
            isClickable = true
            isFocusable = true
            addView(
                bellIcon,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                notificationBadge,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(17),
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dp(-2)
                    marginEnd = dp(-2)
                }
            )
            setOnClickListener { showNotificationsDialog() }
        }
        header.addView(
            notificationButton,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(10) }
        )

        val avatarFrame = FrameLayout(this).apply {
            contentDescription = "Account menu"
            background = rippleOval(forestLight, line, primaryRipple(28))
            elevation = dp(2).toFloat()
            clipToOutline = true
            isClickable = true
            isFocusable = true
            setOnClickListener { showAccountMenu(it) }
        }

        profileAvatarText = TextView(this).apply {
            text = buildUserInitial()
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(forest)
            gravity = Gravity.CENTER
        }
        avatarFrame.addView(
            profileAvatarText,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        if (profileAvatarText.text.isNullOrBlank()) {
            profileAvatarText.visibility = View.GONE
            avatarFrame.addView(
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(11), dp(11), dp(11), dp(11))
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PERSON, accent))
                },
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        profileAvatarImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        avatarFrame.addView(
            profileAvatarImage,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        header.addView(avatarFrame, LinearLayout.LayoutParams(dp(42), dp(42)))
        FirebaseAuth.getInstance().currentUser?.photoUrl?.let { loadProfilePhoto(it) }
        return header
    }

    private fun showAccountMenu(anchor: View) {
        val user = FirebaseAuth.getInstance().currentUser
        val shownName = user?.displayName?.trim()?.takeIf { it.isNotBlank() }
        val shownEmail = user?.email?.trim()?.takeIf { it.isNotBlank() }
        PopupMenu(this, anchor).apply {
            if (!shownName.isNullOrBlank()) {
                menu.add(shownName).isEnabled = false
            }
            if (!shownEmail.isNullOrBlank()) {
                menu.add(shownEmail).isEnabled = false
            }
            menu.add("Edit my name").setOnMenuItemClickListener {
                showEditDisplayNameDialog(isOnboarding = false)
                true
            }
            val inviteLabel = if (pendingInvitations.isNotEmpty()) {
                "Invitations (${pendingInvitations.size})"
            } else {
                "Invitations"
            }
            menu.add(inviteLabel).setOnMenuItemClickListener {
                showInvitationsDialog()
                true
            }
            menu.add("Theme (${themePalette.name})").setOnMenuItemClickListener {
                AppTheme.showPickerDialog(this@MainActivity) {
                    recreate()
                }
                true
            }
            if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                menu.add("Seed sample groups (2 × 100)").setOnMenuItemClickListener {
                    val activeUser = FirebaseAuth.getInstance().currentUser
                    if (activeUser == null) {
                        Toast.makeText(this@MainActivity, "Please sign in first.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@MainActivity, "Creating sample groups…", Toast.LENGTH_SHORT).show()
                        DebugSampleDataSeeder.seedBothGroups(activeUser) { result ->
                            if (isFinishing || isDestroyed) return@seedBothGroups
                            result.onSuccess { msg ->
                                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                                refreshGroups(showSkeletonIfEmpty = false, userInitiated = true)
                            }.onFailure { err ->
                                Log.w("MainActivity", "Sample seeding failed", err)
                                Toast.makeText(
                                    this@MainActivity,
                                    "Seed failed: ${err.message}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                    true
                }
            }
            menu.add("Sign out").setOnMenuItemClickListener {
                signOut()
                true
            }
        }.show()
    }

    private fun buildHeroCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = HeroCardDrawable(forest, forestMid, dp(24).toFloat())
            elevation = dp(4).toFloat()
            clipToOutline = true
        }

        // Top row: Eyebrow + segmented toggle
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroEyebrowText = label("SPENDING THIS MONTH", 10.5f, themePalette.primaryOnDarkMuted, true).apply {
            letterSpacing = 0.08f
        }
        topRow.addView(
            heroEyebrowText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val togglePill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(Color.argb(42, 255, 255, 255), 16)
        }
        heroMonthToggle = TextView(this).apply {
            text = "Month"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(5), dp(11), dp(5))
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { setSpendPeriod(SpendPeriod.MONTH) }
        }
        heroAllTimeToggle = TextView(this).apply {
            text = "All time"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(5), dp(11), dp(5))
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { setSpendPeriod(SpendPeriod.ALL_TIME) }
        }
        togglePill.addView(heroMonthToggle)
        togglePill.addView(heroAllTimeToggle)
        topRow.addView(togglePill)
        card.addView(topRow)

        // Primary amount
        heroAmountText = label("—", 32f, Color.WHITE, true).apply {
            letterSpacing = -0.03f
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(heroAmountText)

        heroSubtext = label(monthDisplayFormat.format(Date()), 12.5f, themePalette.primaryOnDarkSubtle, false).apply {
            setPadding(0, dp(2), 0, 0)
        }
        card.addView(heroSubtext)

        // Personal vs Shared ratio bar
        heroSplitContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val barTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(Color.argb(40, 255, 255, 255), 4)
            clipToOutline = true
        }
        heroPersonalBar = View(this).apply {
            setBackgroundColor(personalBarColor)
        }
        heroSharedBar = View(this).apply {
            setBackgroundColor(sharedBarColor)
        }
        barTrack.addView(heroPersonalBar, LinearLayout.LayoutParams(0, dp(6), 1f))
        barTrack.addView(heroSharedBar, LinearLayout.LayoutParams(0, dp(6), 1f))
        heroSplitContainer.addView(barTrack, margins(top = 14, bottom = 7))

        val legendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        legendRow.addView(dotView(personalBarColor), LinearLayout.LayoutParams(dp(7), dp(7)).apply {
            marginEnd = dp(6)
        })
        heroPersonalLegend = label("", 11f, themePalette.primaryOnDarkSubtle, false)
        legendRow.addView(heroPersonalLegend, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(14)
        })
        legendRow.addView(dotView(sharedBarColor), LinearLayout.LayoutParams(dp(7), dp(7)).apply {
            marginEnd = dp(6)
        })
        heroSharedLegend = label("", 11f, themePalette.primaryOnDarkMuted, false)
        legendRow.addView(heroSharedLegend)
        heroSplitContainer.addView(legendRow)
        card.addView(heroSplitContainer)

        // Divider
        card.addView(
            View(this).apply { setBackgroundColor(Color.argb(40, 255, 255, 255)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(16)
                bottomMargin = dp(14)
            }
        )

        // 3-column summary stats
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stat1 = buildHeroStatColumn("ALL TIME")
        heroStat1Label = stat1.first
        heroStat1Value = stat1.second
        val stat2 = buildHeroStatColumn("GROUPS")
        heroStat2Value = stat2.second
        val stat3 = buildHeroStatColumn("THIS MO.")
        heroStat3Label = stat3.first
        heroStat3Value = stat3.second

        statsRow.addView(stat1.third, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(stat2.third, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.75f))
        statsRow.addView(heroStatDivider())
        statsRow.addView(stat3.third, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f))
        card.addView(statsRow)

        updatePeriodToggleStyles()
        return card
    }

    private fun buildHeroStatColumn(title: String): Triple<TextView, TextView, LinearLayout> {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val lbl = label(title, 9.5f, themePalette.primaryOnDarkMuted, true).apply {
            letterSpacing = 0.07f
        }
        val value = label("—", 14.5f, Color.WHITE, true).apply {
            setPadding(0, dp(3), 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(lbl)
        col.addView(value)
        return Triple(lbl, value, col)
    }

    private fun heroStatDivider(): View = View(this).apply {
        setBackgroundColor(Color.argb(38, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(28)).apply {
            marginStart = dp(10)
            marginEnd = dp(10)
        }
    }

    private fun dotView(color: Int): View = View(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun setSpendPeriod(period: SpendPeriod) {
        if (activePeriod == period) return
        activePeriod = period
        updatePeriodToggleStyles()
        if (hasLoadedGroups) {
            updateHeroMetrics()
            renderGroupList()
        }
    }

    private fun updatePeriodToggleStyles() {
        val monthSelected = activePeriod == SpendPeriod.MONTH
        heroMonthToggle.background = if (monthSelected) rounded(Color.WHITE, 13) else null
        heroMonthToggle.setTextColor(if (monthSelected) forest else themePalette.primaryOnDarkSubtle)
        heroAllTimeToggle.background = if (!monthSelected) rounded(Color.WHITE, 13) else null
        heroAllTimeToggle.setTextColor(if (!monthSelected) forest else themePalette.primaryOnDarkSubtle)
    }

    private fun buildSearchBar(): LinearLayout {
        searchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(2), dp(8), dp(2))
            background = rounded(surface, 16, line)
            elevation = dp(1).toFloat()
            visibility = View.GONE
        }
        searchContainer.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_SEARCH, subtle))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
        )
        searchInput = EditText(this).apply {
            hint = "Search groups…"
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(subtle)
            background = null
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(0, dp(10), 0, dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    searchClearButton.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                    renderGroupList()
                }
            })
        }
        searchContainer.addView(searchInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        searchClearButton = ImageView(this).apply {
            contentDescription = "Clear search"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(9), dp(9), dp(9), dp(9))
            setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CLOSE, muted))
            background = rippleOval(Color.TRANSPARENT, null, primaryRipple(24))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener { searchInput.setText("") }
        }
        searchContainer.addView(searchClearButton, LinearLayout.LayoutParams(dp(34), dp(34)))
        return searchContainer
    }

    private fun buildCreateGroupFab(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(18), 0, dp(22), 0)
        background = rippleRounded(forest, 27, null, Color.argb(55, 255, 255, 255))
        elevation = dp(6).toFloat()
        isClickable = true
        isFocusable = true
        contentDescription = "Create a new group"
        addView(
            ImageView(this@MainActivity).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PLUS, Color.WHITE))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        )
        addView(label("New group", 14.5f, Color.WHITE, true))
        setOnClickListener { showCreateGroupDialog() }
    }

    private fun refreshGroups(showSkeletonIfEmpty: Boolean = true, userInitiated: Boolean = false) {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        if (isLoadingGroups && !userInitiated) return
        isLoadingGroups = true
        setRefreshButtonBusy(true)
        if (showSkeletonIfEmpty && !hasLoadedGroups) {
            renderLoadingState()
        }
        val monthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        repository.getNotifications(currentUser.uid) { notifResult ->
            if (isFinishing || isDestroyed) return@getNotifications
            notifResult.onSuccess { list ->
                notifications = list
                updateNotificationBadge()
            }.onFailure { err ->
                Log.w("MainActivity", "Could not load notifications", err)
            }
        }
        repository.getPendingInvitations(currentUser.email) { inviteResult ->
            if (isFinishing || isDestroyed) return@getPendingInvitations
            inviteResult.onSuccess { invites ->
                pendingInvitations = invites
                updateNotificationBadge()
                if (hasLoadedGroups) {
                    renderGroupList()
                }
                if (openInvitationsWhenLoaded) {
                    openInvitationsWhenLoaded = false
                    showInvitationsDialog()
                }
            }.onFailure { err ->
                Log.w("MainActivity", "Could not load pending invitations", err)
            }
        }
        repository.getGroups(monthPrefix, currentUser.uid, currentUser.email) { result ->
            if (isFinishing || isDestroyed) return@getGroups
            isLoadingGroups = false
            setRefreshButtonBusy(false)
            result.onSuccess { groups ->
                allGroups = groups
                hasLoadedGroups = true
                lastLoadError = null
                ensureActiveFilterStillValid()
                updateHeroMetrics()
                updateControlsVisibility()
                renderFilterChips()
                renderGroupList()
                if (userInitiated) {
                    Toast.makeText(this, "Groups updated", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { error ->
                Log.w("MainActivity", "Could not load groups from Firestore", error)
                lastLoadError = error
                if (!hasLoadedGroups) {
                    updateHeroMetrics()
                    controlsContainer.visibility = View.GONE
                    renderErrorState()
                } else {
                    Toast.makeText(this, "Couldn't refresh groups. Check your connection.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setRefreshButtonBusy(busy: Boolean) {
        if (!::notificationButton.isInitialized) return
        notificationButton.alpha = if (busy) 0.72f else 1f
    }

    private fun updateNotificationBadge() {
        if (!::notificationBadge.isInitialized) return
        val unread = notifications.count { !it.isRead } + pendingInvitations.size
        if (unread > 0) {
            notificationBadge.text = if (unread > 9) "9+" else "$unread"
            notificationBadge.visibility = View.VISIBLE
        } else {
            notificationBadge.visibility = View.GONE
        }
    }

    private fun formatRelativeTime(millis: Long): String {
        if (millis <= 0L) return ""
        val diffSec = ((System.currentTimeMillis() - millis) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60 -> "Just now"
            diffSec < 3600 -> "${diffSec / 60}m ago"
            diffSec < 86400 -> "${diffSec / 3600}h ago"
            diffSec < 7 * 86400 -> "${diffSec / 86400}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
        }
    }

    private fun showNotificationsDialog() {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        lateinit var dialog: AlertDialog

        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val markAllBtn = TextView(this).apply {
            text = "Mark read"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = rounded(forestLight, 10, themePalette.primaryBorder)
            isClickable = true
            isFocusable = true
        }
        val clearBtn = TextView(this).apply {
            text = "Clear"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(errorInk)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = rounded(errorBg, 10, errorBorder)
            isClickable = true
            isFocusable = true
        }

        fun rebuildList() {
            listBox.removeAllViews()
            val unreadIds = notifications.filter { !it.isRead }.map { it.id }
            markAllBtn.visibility = if (unreadIds.isNotEmpty()) View.VISIBLE else View.GONE
            clearBtn.visibility = if (notifications.isNotEmpty()) View.VISIBLE else View.GONE

            if (pendingInvitations.isEmpty() && notifications.isEmpty()) {
                listBox.addView(
                    LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(16), dp(26), dp(16), dp(26))
                        background = rounded(canvas, 14, line)
                        addView(label("No notifications yet", 14f, ink, true).apply {
                            gravity = Gravity.CENTER
                        })
                        addView(
                            label(
                                "Group invites, responses, and expense updates will appear here.",
                                12f,
                                muted,
                                false
                            ).apply {
                                gravity = Gravity.CENTER
                                setPadding(0, dp(4), 0, 0)
                            }
                        )
                    }
                )
                return
            }

            // Pending invitations pinned at top
            pendingInvitations.forEach { invite ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(11), dp(12), dp(11))
                    background = rounded(forestLight, 14, themePalette.primaryBorder)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialog.dismiss()
                        showInvitationsDialog()
                    }
                    addView(
                        ImageView(this@MainActivity).apply {
                            setImageDrawable(
                                ExpenseSubcategories.iconDrawable(
                                    "M4,6H20A1,1 0 0,1 21,7V17A1,1 0 0,1 20,18H4A1,1 0 0,1 3,17V7A1,1 0 0,1 4,6ZM3,7L12,13L21,7",
                                    accent
                                )
                            )
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setPadding(dp(8), dp(8), dp(8), dp(8))
                            background = rounded(surface, 10, themePalette.primaryBorder)
                        },
                        LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) }
                    )
                    val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(label("Group invitation · ${invite.name}", 13f, accent, true))
                    val inviterText = if (!invite.ownerEmail.isNullOrBlank()) {
                        "From ${invite.ownerEmail} · Tap to review"
                    } else {
                        "Tap to accept or decline"
                    }
                    col.addView(
                        label(inviterText, 11.5f, muted, false).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    )
                    addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(
                        View(this@MainActivity).apply {
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                setColor(Color.rgb(210, 56, 66))
                            }
                        },
                        LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginStart = dp(8) }
                    )
                }
                listBox.addView(row, margins(bottom = 8))
            }

            // Stored notifications newest first
            notifications.forEachIndexed { idx, notif ->
                val isInviteDeclined = notif.title.contains("declined", ignoreCase = true)
                val isInviteAccepted = notif.title.contains("accepted", ignoreCase = true)
                val iconSpec = when {
                    isInviteDeclined -> Triple("M6,6L18,18M18,6L6,18", errorInk, errorBg)
                    isInviteAccepted -> Triple("M5,13L9.5,17.5L19,7", accent, forestLight)
                    notif.title.contains("edited", ignoreCase = true) -> Triple(
                        "M16.5,3.5A2.12,2.12 0 0,1 19.5,6.5L7,19L3,20L4,16ZM15,5L19,9",
                        themePalette.amberText,
                        themePalette.amberBg
                    )
                    else -> Triple(ICON_WALLET, accent, forestLight)
                }
                val (iconPath, iconFg, iconBg) = iconSpec
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background = rounded(
                        if (!notif.isRead) forestLight else canvas,
                        14,
                        if (!notif.isRead) themePalette.primaryBorder else line
                    )
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (!notif.isRead) {
                            repository.markNotificationRead(currentUser.uid, notif.id)
                            notifications = notifications.map {
                                if (it.id == notif.id) it.copy(isRead = true) else it
                            }
                            updateNotificationBadge()
                            rebuildList()
                        }
                        if (notif.groupId.isNotBlank()) {
                            dialog.dismiss()
                            if (notif.type == "expense" && (notif.expenseId.isNotBlank() || notif.splitId.isNotBlank())) {
                                startActivity(
                                    Intent(this@MainActivity, ExpenseDetailsActivity::class.java).apply {
                                        putExtra(ExpenseDetailsActivity.EXTRA_GROUP_ID, notif.groupId)
                                        putExtra(ExpenseDetailsActivity.EXTRA_GROUP_NAME, notif.groupName)
                                        if (notif.splitId.isNotBlank()) {
                                            putExtra(ExpenseDetailsActivity.EXTRA_SPLIT_ID, notif.splitId)
                                        } else {
                                            putExtra(ExpenseDetailsActivity.EXTRA_EXPENSE_ID, notif.expenseId)
                                        }
                                    }
                                )
                            } else {
                                startActivity(
                                    Intent(this@MainActivity, GroupExpensesActivity::class.java)
                                        .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, notif.groupId)
                                )
                            }
                        }
                    }
                    addView(
                        ImageView(this@MainActivity).apply {
                            setImageDrawable(ExpenseSubcategories.iconDrawable(iconPath, iconFg))
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setPadding(dp(8), dp(8), dp(8), dp(8))
                            background = rounded(iconBg, 10)
                        },
                        LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) }
                    )
                    val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                    val topLine = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    topLine.addView(
                        label(notif.title, 13f, ink, !notif.isRead).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        },
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(6)
                        }
                    )
                    topLine.addView(label(formatRelativeTime(notif.createdAtMillis), 10.5f, muted, false))
                    col.addView(topLine)
                    col.addView(
                        label(notif.body, 11.5f, muted, false).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                            setPadding(0, dp(2), 0, 0)
                        }
                    )
                    addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
                listBox.addView(row, margins(bottom = if (idx == notifications.lastIndex) 0 else 8))
            }
        }

        markAllBtn.setOnClickListener {
            val unreadIds = notifications.filter { !it.isRead }.map { it.id }
            repository.markAllNotificationsRead(currentUser.uid, unreadIds) { res ->
                if (isFinishing || isDestroyed) return@markAllNotificationsRead
                res.onSuccess {
                    notifications = notifications.map { it.copy(isRead = true) }
                    updateNotificationBadge()
                    rebuildList()
                }
            }
        }
        clearBtn.setOnClickListener {
            val allIds = notifications.map { it.id }
            repository.clearAllNotifications(currentUser.uid, allIds) { res ->
                if (isFinishing || isDestroyed) return@clearAllNotifications
                res.onSuccess {
                    notifications = emptyList()
                    updateNotificationBadge()
                    rebuildList()
                }
            }
        }
        rebuildList()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(14))
            background = rounded(surface, 22, line)
            val headerRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    label("Notifications", 19f, ink, true),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                addView(
                    markAllBtn,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(6)
                    }
                )
                addView(clearBtn)
            }
            addView(headerRow, margins(bottom = 14))
            val scroll = ScrollView(this@MainActivity).apply {
                isVerticalScrollBarEnabled = false
                addView(listBox)
            }
            addView(
                scroll,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (resources.displayMetrics.heightPixels * 0.56f).toInt().coerceAtMost(dp(440))
                )
            )
            addView(
                TextView(this@MainActivity).apply {
                    text = "Close"
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(muted)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(12), dp(16), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { dialog.dismiss() }
                },
                margins(top = 6)
            )
        }
        val outer = FrameLayout(this).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(
                card,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        dialog = AlertDialog.Builder(this).setView(outer).create()
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun ensureActiveFilterStillValid() {
        val stillHas = when (activeFilter) {
            GroupFilter.ALL -> true
            GroupFilter.PERSONAL -> allGroups.any { it.isPersonal }
            GroupFilter.MULTI_FAMILY -> allGroups.any { it.isMultiFamily }
            GroupFilter.SHARED -> allGroups.any { !it.isPersonal && !it.isMultiFamily }
        }
        if (!stillHas) activeFilter = GroupFilter.ALL
    }

    private fun updateHeroMetrics() {
        val viewingMonth = activePeriod == SpendPeriod.MONTH
        heroEyebrowText.text = if (viewingMonth) "SPENDING THIS MONTH" else "ALL-TIME SPENDING"

        if (!hasLoadedGroups) {
            heroAmountText.text = "—"
            heroSubtext.text = if (lastLoadError != null) "Unable to sync right now" else monthDisplayFormat.format(Date())
            heroSplitContainer.visibility = View.GONE
            heroStat1Label.text = if (viewingMonth) "ALL TIME" else "THIS MONTH"
            heroStat1Value.text = "—"
            heroStat2Value.text = "—"
            heroStat3Label.text = if (viewingMonth) "THIS MO." else "EXPENSES"
            heroStat3Value.text = "—"
            return
        }

        val monthTotal = allGroups.sumOf { it.thisMonthTotal }
        val allTimeTotal = allGroups.sumOf { it.monthlyTotal }
        val monthExpenses = allGroups.sumOf { it.thisMonthExpenseCount }
        val totalExpenses = allGroups.sumOf { it.expenseCount }

        val primaryTotal = if (viewingMonth) monthTotal else allTimeTotal
        heroAmountText.text = formatRupee(primaryTotal, allowDecimals = primaryTotal > 0.0 && primaryTotal % 1.0 != 0.0)
        heroSubtext.text = if (viewingMonth) {
            "${monthDisplayFormat.format(Date())} · ${pluralize(monthExpenses, "expense")}"
        } else {
            "Across ${pluralize(allGroups.size, "group")} · ${pluralize(totalExpenses, "expense")}"
        }

        val personalSpend = allGroups.filter { it.isPersonal }
            .sumOf { if (viewingMonth) it.thisMonthTotal else it.monthlyTotal }
        val sharedSpend = allGroups.filter { !it.isPersonal }
            .sumOf { if (viewingMonth) it.thisMonthTotal else it.monthlyTotal }
        val combined = personalSpend + sharedSpend

        if (combined > 0.0 && (personalSpend > 0.0 || sharedSpend > 0.0) && allGroups.size > 1) {
            heroSplitContainer.visibility = View.VISIBLE
            val pWeight = personalSpend.coerceAtLeast(0.0).toFloat()
            val sWeight = sharedSpend.coerceAtLeast(0.0).toFloat()
            (heroPersonalBar.layoutParams as LinearLayout.LayoutParams).apply {
                weight = if (pWeight > 0f) pWeight else 0f
                heroPersonalBar.layoutParams = this
            }
            (heroSharedBar.layoutParams as LinearLayout.LayoutParams).apply {
                weight = if (sWeight > 0f) sWeight else 0f
                heroSharedBar.layoutParams = this
            }
            heroPersonalLegend.text = "Personal ${formatRupeeCompact(personalSpend)}"
            heroSharedLegend.text = "Shared ${formatRupeeCompact(sharedSpend)}"
        } else {
            heroSplitContainer.visibility = View.GONE
        }

        if (viewingMonth) {
            heroStat1Label.text = "ALL TIME"
            heroStat1Value.text = formatRupeeCompact(allTimeTotal)
            heroStat3Label.text = "THIS MO."
            heroStat3Value.text = "$monthExpenses"
        } else {
            heroStat1Label.text = "THIS MONTH"
            heroStat1Value.text = formatRupeeCompact(monthTotal)
            heroStat3Label.text = "EXPENSES"
            heroStat3Value.text = "$totalExpenses"
        }
        heroStat2Value.text = "${allGroups.size}"
    }

    private fun updateControlsVisibility() {
        val showSearch = allGroups.size >= 3
        val showChips = allGroups.size >= 2
        searchContainer.visibility = if (showSearch) View.VISIBLE else View.GONE
        filterChipsScroll.visibility = if (showChips) View.VISIBLE else View.GONE
        controlsContainer.visibility = if (showSearch || showChips) View.VISIBLE else View.GONE
        if (!showSearch && searchQuery.isNotEmpty()) {
            searchInput.setText("")
        }
    }

    private fun renderFilterChips() {
        filterChipsRow.removeAllViews()
        val counts = mapOf(
            GroupFilter.ALL to allGroups.size,
            GroupFilter.SHARED to allGroups.count { !it.isPersonal && !it.isMultiFamily },
            GroupFilter.MULTI_FAMILY to allGroups.count { it.isMultiFamily },
            GroupFilter.PERSONAL to allGroups.count { it.isPersonal }
        )
        val visibleFilters = GroupFilter.entries.filter {
            it == GroupFilter.ALL || (counts[it] ?: 0) > 0
        }
        visibleFilters.forEachIndexed { index, filter ->
            val selected = filter == activeFilter
            val count = counts[filter] ?: 0
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(8), dp(12), dp(8))
                background = rippleRounded(
                    color = if (selected) forest else surface,
                    radiusDp = 20,
                    stroke = if (selected) null else line,
                    rippleColor = if (selected) Color.argb(55, 255, 255, 255) else primaryRipple(24)
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (activeFilter != filter) {
                        activeFilter = filter
                        renderFilterChips()
                        renderGroupList()
                    }
                }
            }
            chip.addView(label(filter.label, 12.5f, if (selected) Color.WHITE else ink, selected))
            chip.addView(
                TextView(this).apply {
                    text = "$count"
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (selected) Color.WHITE else muted)
                    setPadding(dp(6), dp(1), dp(6), dp(1))
                    background = rounded(
                        if (selected) Color.argb(46, 255, 255, 255) else surfaceMuted,
                        10
                    )
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(6) }
            )
            filterChipsRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index < visibleFilters.lastIndex) marginEnd = dp(8)
                }
            )
        }
    }

    private fun renderLoadingState() {
        groupList.removeAllViews()
        groupList.addView(label("LOADING GROUPS", 10.5f, subtle, true).apply {
            letterSpacing = 0.08f
        }, margins(bottom = 10))
        repeat(3) { index ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(16), dp(14))
                background = rounded(surface, 20, line)
                alpha = 1f - (index * 0.16f)
            }
            card.addView(View(this).apply { background = rounded(surfaceMuted, 14) }, LinearLayout.LayoutParams(dp(46), dp(46)))
            val lines = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), 0, dp(16), 0)
            }
            lines.addView(View(this).apply { background = rounded(surfaceMuted, 6) }, LinearLayout.LayoutParams(dp(if (index == 0) 110 else 148), dp(13)))
            lines.addView(View(this).apply { background = rounded(surfaceMuted, 5) }, LinearLayout.LayoutParams(dp(92), dp(10)).apply { topMargin = dp(8) })
            card.addView(lines, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(View(this).apply { background = rounded(surfaceMuted, 6) }, LinearLayout.LayoutParams(dp(58), dp(14)))
            groupList.addView(card, margins(bottom = 10))
        }
    }

    private fun renderEmptyState() {
        val empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(34), dp(24), dp(30))
            background = rounded(surface, 22, line)
            elevation = dp(1).toFloat()
        }
        empty.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_WALLET, accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(15), dp(15), dp(15), dp(15))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(forestLight)
                }
            },
            LinearLayout.LayoutParams(dp(56), dp(56))
        )
        empty.addView(label("No groups yet", 17f, ink, true), margins(top = 14))
        empty.addView(
            label("Create a group for a trip, home, or shared bills to start tracking expenses.", 13f, muted, false).apply {
                gravity = Gravity.CENTER
            },
            margins(top = 6, bottom = 18)
        )
        empty.addView(
            TextView(this).apply {
                text = "Create your first group"
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(20), dp(11), dp(20), dp(11))
                background = rippleRounded(forest, 22, null, Color.argb(55, 255, 255, 255))
                isClickable = true
                isFocusable = true
                setOnClickListener { showCreateGroupDialog() }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        groupList.addView(empty, matchWrap())
    }

    private fun renderNoMatchesState() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(28), dp(24), dp(26))
            background = rounded(surface, 22, line)
        }
        card.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_SEARCH, muted))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(13), dp(13), dp(13), dp(13))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(surfaceMuted)
                }
            },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )
        card.addView(label("No matching groups", 16f, ink, true), margins(top = 12))
        val hintText = if (searchQuery.isNotBlank()) {
            "Nothing matches \"$searchQuery\"."
        } else {
            "No groups under ${activeFilter.label}."
        }
        card.addView(
            label(hintText, 13f, muted, false).apply { gravity = Gravity.CENTER },
            margins(top = 4, bottom = 14)
        )
        card.addView(
            TextView(this).apply {
                text = "Clear filters"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(accent)
                setPadding(dp(16), dp(9), dp(16), dp(9))
                background = rippleRounded(forestLight, 18, null, primaryRipple(28))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    activeFilter = GroupFilter.ALL
                    if (::searchInput.isInitialized && searchInput.text.isNotEmpty()) {
                        searchInput.setText("")
                    } else {
                        renderFilterChips()
                        renderGroupList()
                    }
                }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        groupList.addView(card, matchWrap())
    }

    private fun buildInvitationsBanner(): LinearLayout {
        val count = pendingInvitations.size
        val title = if (count == 1) "1 pending invitation" else "$count pending invitations"
        val previewNames = pendingInvitations.take(2).joinToString(", ") { it.name }
        val extra = if (count > 2) " +${count - 2} more" else ""
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rippleRounded(
                forestLight,
                18,
                themePalette.primaryBorder,
                primaryRipple(28)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { showInvitationsDialog() }
            addView(
                ImageView(this@MainActivity).apply {
                    setImageDrawable(
                        ExpenseSubcategories.iconDrawable(
                            "M4,6H20A1,1 0 0,1 21,7V17A1,1 0 0,1 20,18H4A1,1 0 0,1 3,17V7A1,1 0 0,1 4,6ZM3,7L12,13L21,7",
                            accent
                        )
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(9), dp(9), dp(9), dp(9))
                    background = rounded(surface, 12, themePalette.primaryBorder)
                },
                LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) }
            )
            val textCol = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            textCol.addView(label(title, 14f, accent, true))
            textCol.addView(
                label("$previewNames$extra", 12f, muted, false).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(1), 0, 0)
                }
            )
            addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                TextView(this@MainActivity).apply {
                    text = "Review"
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    background = rounded(forest, 12)
                }
            )
        }
    }

    private fun showInvitationsDialog() {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val userEmail = currentUser?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        lateinit var dialog: AlertDialog

        val listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun rebuildInviteRows() {
            listBox.removeAllViews()
            if (pendingInvitations.isEmpty()) {
                listBox.addView(
                    LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(16), dp(22), dp(16), dp(22))
                        background = rounded(canvas, 14, line)
                        addView(label("No pending invitations", 14f, ink, true).apply {
                            gravity = Gravity.CENTER
                        })
                        addView(
                            label("You'll see new group invites here before joining.", 12f, muted, false).apply {
                                gravity = Gravity.CENTER
                                setPadding(0, dp(4), 0, 0)
                            }
                        )
                    }
                )
                return
            }

            pendingInvitations.forEachIndexed { idx, invite ->
                val itemCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(13), dp(12), dp(13), dp(12))
                    background = rounded(canvas, 15, line)
                }
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val badge = if (invite.isMultiFamily) {
                    ImageView(this).apply {
                        setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_LEDGER, accent))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setPadding(dp(9), dp(9), dp(9), dp(9))
                        background = rounded(forestLight, 11)
                    }
                } else {
                    TextView(this).apply {
                        text = invite.name.trim().take(2).uppercase(Locale.getDefault()).ifBlank { "G" }
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        setTextColor(accent)
                        background = rounded(forestLight, 11)
                    }
                }
                topRow.addView(badge, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(10) })
                val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                metaCol.addView(
                    label(invite.name, 14.5f, ink, true).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }
                )
                val metaParts = mutableListOf<String>()
                metaParts += if (invite.isMultiFamily) "Ledger group" else "Shared group"
                if (invite.memberCount > 0) {
                    metaParts += pluralize(invite.memberCount, "member")
                }
                metaCol.addView(
                    label(metaParts.joinToString(" · "), 11.5f, muted, false)
                )
                if (!invite.ownerEmail.isNullOrBlank()) {
                    metaCol.addView(
                        label("Invited by ${invite.ownerEmail}", 11f, accent, false).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            setPadding(0, dp(1), 0, 0)
                        }
                    )
                }
                topRow.addView(metaCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                itemCard.addView(topRow)

                val btnRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                lateinit var declineBtn: TextView
                lateinit var acceptBtn: TextView

                declineBtn = TextView(this).apply {
                    text = "Decline"
                    textSize = 12.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(errorInk)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    background = rounded(errorBg, 11, errorBorder)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (userEmail.isBlank()) return@setOnClickListener
                        declineBtn.isEnabled = false
                        acceptBtn.isEnabled = false
                        repository.declineInvitation(invite.id, userEmail) { res ->
                            if (isFinishing || isDestroyed) return@declineInvitation
                            res.onSuccess {
                                pendingInvitations = pendingInvitations.filter { it.id != invite.id }
                                if (invite.ownerUid.isNotBlank()) {
                                    repository.sendInAppNotification(
                                        recipientUids = listOf(invite.ownerUid),
                                        type = "invite_response",
                                        title = "Invitation declined",
                                        body = "$userEmail declined your invite to ${invite.name}",
                                        groupId = invite.id,
                                        groupName = invite.name
                                    )
                                }
                                updateNotificationBadge()
                                Toast.makeText(this@MainActivity, "Invitation declined", Toast.LENGTH_SHORT).show()
                                rebuildInviteRows()
                                renderGroupList()
                            }.onFailure { err ->
                                declineBtn.isEnabled = true
                                acceptBtn.isEnabled = true
                                Log.w("MainActivity", "Decline invite failed", err)
                                Toast.makeText(this@MainActivity, "Couldn't decline invitation.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                acceptBtn = TextView(this).apply {
                    text = "Accept"
                    textSize = 12.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    background = rounded(forest, 11)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (userEmail.isBlank()) return@setOnClickListener
                        declineBtn.isEnabled = false
                        acceptBtn.isEnabled = false
                        repository.acceptInvitation(invite.id, userEmail) { res ->
                            if (isFinishing || isDestroyed) return@acceptInvitation
                            res.onSuccess {
                                pendingInvitations = pendingInvitations.filter { it.id != invite.id }
                                if (invite.ownerUid.isNotBlank()) {
                                    repository.sendInAppNotification(
                                        recipientUids = listOf(invite.ownerUid),
                                        type = "invite_response",
                                        title = "Invitation accepted",
                                        body = "$userEmail joined ${invite.name}",
                                        groupId = invite.id,
                                        groupName = invite.name
                                    )
                                }
                                updateNotificationBadge()
                                Toast.makeText(this@MainActivity, "Joined ${invite.name}", Toast.LENGTH_SHORT).show()
                                rebuildInviteRows()
                                refreshGroups(showSkeletonIfEmpty = false)
                            }.onFailure { err ->
                                declineBtn.isEnabled = true
                                acceptBtn.isEnabled = true
                                Log.w("MainActivity", "Accept invite failed", err)
                                Toast.makeText(this@MainActivity, "Couldn't accept invitation.", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                btnRow.addView(declineBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                })
                btnRow.addView(acceptBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                itemCard.addView(btnRow, margins(top = 10))
                listBox.addView(itemCard, margins(bottom = if (idx == pendingInvitations.lastIndex) 0 else 10))
            }
        }
        rebuildInviteRows()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            background = rounded(surface, 22, line)
            addView(label("Group invitations", 19f, ink, true))
            addView(
                label("Accept an invitation to join and view its expenses.", 12.5f, muted, false).apply {
                    setPadding(0, dp(3), 0, dp(14))
                }
            )
            val scroll = ScrollView(this@MainActivity).apply {
                isVerticalScrollBarEnabled = false
                addView(listBox)
            }
            addView(
                scroll,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            addView(
                TextView(this@MainActivity).apply {
                    text = "Close"
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(muted)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(12), dp(16), dp(6))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { dialog.dismiss() }
                },
                margins(top = 6)
            )
        }

        val outer = FrameLayout(this).apply {
            setPadding(dp(18), dp(18), dp(18), dp(18))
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

    private fun renderErrorState() {
        groupList.removeAllViews()
        val failed = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(28), dp(24), dp(26))
            background = rounded(errorBg, 22, errorBorder)
        }
        failed.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_ALERT, errorInk))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                }
            },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )
        failed.addView(label("Couldn't load groups", 16f, errorInk, true), margins(top = 12))
        failed.addView(
            label("Check your internet connection and try again.", 12.5f, muted, false).apply {
                gravity = Gravity.CENTER
            },
            margins(top = 5, bottom = 16)
        )
        failed.addView(
            TextView(this).apply {
                text = "Retry"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(22), dp(10), dp(22), dp(10))
                background = rippleRounded(forest, 20, null, Color.argb(55, 255, 255, 255))
                isClickable = true
                isFocusable = true
                setOnClickListener { refreshGroups(showSkeletonIfEmpty = true) }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        groupList.addView(failed, matchWrap())
    }

    private fun renderGroupList() {
        groupList.removeAllViews()
        if (pendingInvitations.isNotEmpty()) {
            groupList.addView(buildInvitationsBanner(), margins(bottom = 16))
        }
        if (allGroups.isEmpty()) {
            renderEmptyState()
            return
        }

        val query = searchQuery.lowercase(Locale.getDefault())
        val filtered = allGroups.filter { group ->
            val matchesFilter = when (activeFilter) {
                GroupFilter.ALL -> true
                GroupFilter.PERSONAL -> group.isPersonal
                GroupFilter.MULTI_FAMILY -> group.isMultiFamily
                GroupFilter.SHARED -> !group.isPersonal && !group.isMultiFamily
            }
            val matchesQuery = query.isEmpty() || group.name.lowercase(Locale.getDefault()).contains(query)
            matchesFilter && matchesQuery
        }

        if (filtered.isEmpty()) {
            renderNoMatchesState()
            return
        }

        val showSectioned = activeFilter == GroupFilter.ALL && query.isEmpty()
        val personalGroups = filtered.filter { it.isPersonal }
        val sharedGroups = sortGroups(filtered.filter { !it.isPersonal })

        if (showSectioned && personalGroups.isNotEmpty() && sharedGroups.isNotEmpty()) {
            groupList.addView(sectionHeader("PERSONAL", null, false), margins(bottom = 8))
            personalGroups.forEach { group ->
                groupList.addView(groupRow(group), margins(bottom = 10))
            }
            groupList.addView(
                sectionHeader("GROUPS", sharedGroups.size, sharedGroups.size >= 2),
                margins(top = 12, bottom = 10)
            )
            sharedGroups.forEach { group ->
                groupList.addView(groupRow(group), margins(bottom = 10))
            }
        } else {
            val headerTitle = when (activeFilter) {
                GroupFilter.ALL -> if (query.isNotEmpty()) "SEARCH RESULTS" else "GROUPS"
                GroupFilter.PERSONAL -> "PERSONAL"
                GroupFilter.MULTI_FAMILY -> "LEDGER GROUPS"
                GroupFilter.SHARED -> "SHARED GROUPS"
            }
            val ordered = if (activeFilter == GroupFilter.PERSONAL) filtered else sortGroups(filtered)
            groupList.addView(
                sectionHeader(headerTitle, ordered.size, ordered.size >= 2),
                margins(bottom = 10)
            )
            ordered.forEach { group ->
                groupList.addView(groupRow(group), margins(bottom = 10))
            }
        }
    }

    private fun sortGroups(groups: List<ExpenseGroup>): List<ExpenseGroup> = when (activeSort) {
        GroupSort.RECENT -> groups.sortedWith(
            compareByDescending<ExpenseGroup> { it.lastExpenseDate.orEmpty() }
                .thenByDescending { it.createdAtMillis }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        GroupSort.HIGHEST_SPEND -> groups.sortedWith(
            compareByDescending<ExpenseGroup> {
                if (activePeriod == SpendPeriod.MONTH) it.thisMonthTotal else it.monthlyTotal
            }.thenByDescending { it.monthlyTotal }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        GroupSort.NAME -> groups.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    private fun sectionHeader(title: String, count: Int?, showSort: Boolean): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            label(title, 10.5f, muted, true).apply {
                letterSpacing = 0.08f
            }
        )
        if (count != null) {
            header.addView(
                TextView(this).apply {
                    text = "$count"
                    textSize = 10.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(muted)
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = rounded(surfaceMuted, 10)
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(7) }
            )
        }
        header.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        if (showSort) {
            val sortPill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = rippleRounded(surface, 12, line, primaryRipple(24))
                isClickable = true
                isFocusable = true
                contentDescription = "Sort groups"
                setOnClickListener { showSortMenu(it) }
            }
            sortPill.addView(
                ImageView(this).apply {
                    setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_SORT, muted))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(5) }
            )
            sortPill.addView(label(activeSort.label, 11f, muted, true))
            header.addView(sortPill)
        }
        return header
    }

    private fun showSortMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            GroupSort.entries.forEach { sortOption ->
                val labelText = if (sortOption == activeSort) "${sortOption.label}  ✓" else sortOption.label
                menu.add(labelText).setOnMenuItemClickListener {
                    if (activeSort != sortOption) {
                        activeSort = sortOption
                        renderGroupList()
                    }
                    true
                }
            }
        }.show()
    }

    private fun groupRow(group: ExpenseGroup): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(12), dp(14))
            background = rippleRounded(surface, 20, line, primaryRipple(22))
            elevation = dp(1).toFloat()
            isClickable = true
            isFocusable = true
        }

        row.addView(buildGroupBadge(group), LinearLayout.LayoutParams(dp(46), dp(46)))

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), 0, dp(8), 0)
        }
        details.addView(
            label(group.name, 15.5f, ink, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )

        val metaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        if (group.isPersonal || group.isMultiFamily) {
            val tagBg = if (group.isPersonal) forestLight else familyBg
            val tagFg = if (group.isPersonal) accent else familyFg
            val tagText = if (group.isPersonal) "Private" else "Ledger"
            metaRow.addView(
                TextView(this).apply {
                    text = tagText
                    textSize = 9.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(tagFg)
                    setPadding(dp(6), dp(2), dp(6), dp(2))
                    background = rounded(tagBg, 6)
                    maxLines = 1
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            )
        }
        val metaParts = mutableListOf<String>()
        if (group.expenseCount == 0) {
            metaParts += "No expenses yet"
        } else {
            metaParts += pluralize(group.expenseCount, "expense")
            formatRelativeDate(group.lastExpenseDate)?.let { metaParts += it }
        }
        metaRow.addView(
            label(metaParts.joinToString(" · "), 12f, muted, false).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        details.addView(metaRow)
        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val viewingMonth = activePeriod == SpendPeriod.MONTH
        val primaryAmount = if (viewingMonth) group.thisMonthTotal else group.monthlyTotal
        val secondaryAmount = if (viewingMonth) group.monthlyTotal else group.thisMonthTotal
        val secondaryLabel = when {
            viewingMonth && secondaryAmount > 0.0 && abs(secondaryAmount - primaryAmount) > 0.01 ->
                "all ${formatRupeeCompact(secondaryAmount)}"
            viewingMonth -> "this month"
            secondaryAmount > 0.0 -> "mo ${formatRupeeCompact(secondaryAmount)}"
            else -> "all time"
        }

        val amountCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(0, 0, dp(6), 0)
        }
        amountCol.addView(
            label(
                formatRupeeCompact(primaryAmount),
                14.5f,
                if (primaryAmount > 0.0) ink else subtle,
                true
            ).apply {
                gravity = Gravity.END
                maxLines = 1
            }
        )
        amountCol.addView(
            label(secondaryLabel, 10.5f, subtle, false).apply {
                gravity = Gravity.END
                maxLines = 1
                setPadding(0, dp(2), 0, 0)
            }
        )
        row.addView(amountCol)

        row.addView(
            ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHEVRON_RIGHT, subtle))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(15), dp(15))
        )

        row.setOnClickListener {
            startActivity(
                Intent(this, GroupExpensesActivity::class.java)
                    .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, group.id)
            )
        }
        return row
    }

    private fun buildGroupBadge(group: ExpenseGroup): View {
        return when {
            group.isPersonal -> ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_PERSON, accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = rounded(forestLight, 14)
            }
            group.isMultiFamily -> ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_LEDGER, familyFg))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(11), dp(11), dp(11), dp(11))
                background = rounded(familyBg, 14)
            }
            else -> {
                val style = sharedBadgePalette[abs(group.id.hashCode()) % sharedBadgePalette.size]
                TextView(this).apply {
                    text = buildMonogram(group.name)
                    textSize = 15.5f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(style.fgColor)
                    background = rounded(style.bgColor, 14)
                }
            }
        }
    }

    private fun buildMonogram(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase(Locale.getDefault())
            words.size == 1 -> words[0].take(1).uppercase(Locale.getDefault())
            else -> "G"
        }
    }

    private fun showCreateGroupDialog() {
        var selectedMultiFamily = false
        lateinit var dialog: AlertDialog

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }

        // Header
        container.addView(label("Create a group", 20f, ink, true).apply {
            letterSpacing = -0.02f
        })
        container.addView(
            label("Track a trip, home, or shared bills in one place.", 13f, muted, false),
            margins(top = 4, bottom = 18)
        )

        // Group name input
        container.addView(
            label("GROUP NAME", 10f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 7)
        )
        val nameInput = EditText(this).apply {
            hint = "e.g. Goa Trip, Flat 402"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(subtle)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = rounded(canvas, 14, line)
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) {
                    rounded(surface, 14, forest, strokeDp = 1.5f)
                } else {
                    rounded(canvas, 14, line)
                }
            }
        }
        container.addView(nameInput, margins(bottom = 18))

        // Group type stacked radio cards
        container.addView(
            label("GROUP TYPE", 10f, muted, true).apply { letterSpacing = 0.08f },
            margins(bottom = 9)
        )

        data class TypeCardViews(
            val card: LinearLayout,
            val iconWell: ImageView,
            val iconPath: String,
            val title: TextView,
            val subtitle: TextView,
            val radioFrame: FrameLayout,
            val radioCheck: ImageView
        )

        fun buildTypeCard(
            iconPath: String,
            titleText: String,
            descText: String,
            onSelect: () -> Unit
        ): TypeCardViews {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(13), dp(13), dp(13))
                isClickable = true
                isFocusable = true
                setOnClickListener { onSelect() }
            }
            val iconWell = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(9), dp(9), dp(9), dp(9))
            }
            card.addView(iconWell, LinearLayout.LayoutParams(dp(40), dp(40)))

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(10), 0)
            }
            val title = label(titleText, 14.5f, ink, true)
            val subtitle = label(descText, 12f, muted, false).apply {
                setPadding(0, dp(2), 0, 0)
            }
            textCol.addView(title)
            textCol.addView(subtitle)
            card.addView(textCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val radioFrame = FrameLayout(this)
            val radioCheck = ImageView(this).apply {
                setImageDrawable(ExpenseSubcategories.iconDrawable(ICON_CHECK, Color.WHITE))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
            radioFrame.addView(
                radioCheck,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            card.addView(radioFrame, LinearLayout.LayoutParams(dp(22), dp(22)))

            return TypeCardViews(card, iconWell, iconPath, title, subtitle, radioFrame, radioCheck)
        }

        fun applyCardSelected(views: TypeCardViews, selected: Boolean) {
            views.card.background = if (selected) {
                RippleDrawable(
                    ColorStateList.valueOf(primaryRipple(22)),
                    rounded(forestLight, 16, forest, strokeDp = 1.5f),
                    rounded(Color.WHITE, 16)
                )
            } else {
                RippleDrawable(
                    ColorStateList.valueOf(primaryRipple(18)),
                    rounded(surface, 16, line, strokeDp = 1f),
                    rounded(Color.WHITE, 16)
                )
            }
            views.iconWell.background = rounded(if (selected) forest else themePalette.surfaceMuted, 12)
            views.iconWell.setImageDrawable(
                ExpenseSubcategories.iconDrawable(views.iconPath, if (selected) Color.WHITE else muted)
            )
            views.title.setTextColor(if (selected) forest else ink)
            views.subtitle.setTextColor(if (selected) ink else muted)
            views.subtitle.alpha = if (selected) 0.72f else 1f
            views.radioFrame.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (selected) {
                    setColor(forest)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dpFloat(1.5f), line)
                }
            }
            views.radioCheck.visibility = if (selected) View.VISIBLE else View.GONE
        }

        lateinit var sharedViews: TypeCardViews
        lateinit var ledgerViews: TypeCardViews

        fun updateSelection() {
            applyCardSelected(sharedViews, !selectedMultiFamily)
            applyCardSelected(ledgerViews, selectedMultiFamily)
        }

        sharedViews = buildTypeCard(
            iconPath = ICON_USERS,
            titleText = "Shared",
            descText = "Split directly among individual members."
        ) {
            selectedMultiFamily = false
            updateSelection()
        }
        ledgerViews = buildTypeCard(
            iconPath = ICON_LEDGER,
            titleText = "Ledger group",
            descText = "Organize members into sub-groups like Group 1."
        ) {
            selectedMultiFamily = true
            updateSelection()
        }

        updateSelection()
        container.addView(sharedViews.card, margins(bottom = 10))
        container.addView(ledgerViews.card, margins(bottom = 22))

        // Custom modern action bar
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        val cancelBtn = TextView(this).apply {
            text = "Cancel"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(muted)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = rippleRounded(Color.TRANSPARENT, 14, null, primaryRipple(18))
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        }
        val createBtn = TextView(this).apply {
            text = "Create group"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(11), dp(20), dp(11))
            background = rippleRounded(forest, 14, null, Color.argb(55, 255, 255, 255))
            isClickable = true
            isFocusable = true
        }
        actionsRow.addView(cancelBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(8) })
        actionsRow.addView(createBtn)
        container.addView(actionsRow, matchWrap())

        dialog = AlertDialog.Builder(this)
            .setView(container)
            .create()

        createBtn.setOnClickListener {
            val name = nameInput.text.toString().trim()
            if (name.isBlank()) {
                nameInput.error = "Enter a group name"
                nameInput.requestFocus()
                return@setOnClickListener
            }
            val currentUser = FirebaseAuth.getInstance().currentUser
            if (currentUser == null) {
                nameInput.error = "Please sign in again"
                return@setOnClickListener
            }
            createBtn.isEnabled = false
            createBtn.alpha = 0.65f
            createBtn.text = "Creating…"
            repository.createGroup(
                name = name,
                ownerUid = currentUser.uid,
                ownerName = currentUser.displayName,
                ownerEmail = currentUser.email,
                isMultiFamily = selectedMultiFamily
            ) { result ->
                if (isFinishing || isDestroyed) return@createGroup
                result.onSuccess {
                    dialog.dismiss()
                    refreshGroups(showSkeletonIfEmpty = false)
                }.onFailure { error ->
                    createBtn.isEnabled = true
                    createBtn.alpha = 1f
                    createBtn.text = "Create group"
                    Log.w("MainActivity", "Could not create group in Firestore", error)
                    nameInput.error = "Couldn't create this group. Check Firestore access."
                    Toast.makeText(
                        this,
                        error.localizedMessage ?: "Couldn't save group to Firestore.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        dialog.window?.setBackgroundDrawable(rounded(surface, 24))
        dialog.show()
    }

    private fun formatRelativeDate(isoDate: String?): String? {
        if (isoDate.isNullOrBlank()) return null
        val parsed = runCatching { isoDateFormat.parse(isoDate) }.getOrNull() ?: return null
        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val targetCal = Calendar.getInstance().apply {
            time = parsed
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffDays = ((todayCal.timeInMillis - targetCal.timeInMillis) / 86_400_000L).toInt()
        return when {
            diffDays == 0 -> "Today"
            diffDays == 1 -> "Yesterday"
            todayCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) -> shortMonthFormat.format(parsed)
            else -> oldMonthFormat.format(parsed)
        }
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

    private fun pluralize(count: Int, singular: String): String =
        if (count == 1) "1 $singular" else "$count ${singular}s"

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(
        color: Int,
        radiusDp: Int,
        stroke: Int? = null,
        strokeDp: Float = 1f
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        stroke?.let { setStroke(dpFloat(strokeDp), it) }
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun dpFloat(value: Float): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }

    /** Custom diagonal forest gradient card background with subtle translucent geometric arcs. */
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
            // Soft ambient botanical arcs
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

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE

        override fun getOutline(outline: android.graphics.Outline) {
            if (!bounds.isEmpty) {
                outline.setRoundRect(bounds, cornerRadiusPx)
            }
        }
    }
}
