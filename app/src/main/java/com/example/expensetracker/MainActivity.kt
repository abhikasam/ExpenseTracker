package com.example.expensetracker

import android.app.AlertDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.util.Log
import android.widget.Toast
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : AppCompatActivity() {
    private lateinit var repository: FirestoreExpenseRepository
    private lateinit var groupList: LinearLayout
    private lateinit var accountSubtitleText: TextView
    private val profilePhotoExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var profilePhotoLoad: Future<*>? = null
    private val namePromptPrefs by lazy { getSharedPreferences("expense_tracker_prefs", MODE_PRIVATE) }

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        repository = FirestoreExpenseRepository(this)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        createScreen()
        showLoadingGroups()
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser != null) {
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
        if (::groupList.isInitialized) refreshGroups()
    }

    private fun requireVerifiedSession(): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.isEmailVerified == true) return true
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun signOut() {
        FirebaseAuth.getInstance().signOut()
        startActivity(Intent(this, AuthActivity::class.java))
        finish()
    }

    private fun buildAccountSubtitle(): String {
        val user = FirebaseAuth.getInstance().currentUser
        val name = user?.displayName?.trim()?.takeIf { it.isNotBlank() }
        return if (name != null) "Signed in as $name" else "Keep shared expenses organized in one place."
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
            setPadding(dp(22), dp(10), dp(22), dp(4))
        }
        wrapper.addView(
            label(
                "This is your account display name (separate from names others set for you in their groups).",
                12.5f,
                muted,
                false
            ),
            margins(bottom = 12)
        )
        val nameField = EditText(this).apply {
            hint = "Your name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            isSingleLine = true
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(247, 249, 247), 12, line)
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
            .setTitle(if (isOnboarding) "Set your name" else "Edit my name")
            .setView(wrapper)
            .setNegativeButton(if (isOnboarding) "Skip" else "Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newName = nameField.text.toString().trim()
                if (newName.isBlank()) {
                    nameField.error = "Enter your name"
                    return@setOnClickListener
                }
                if (newName.length > 80) {
                    nameField.error = "Use 80 characters or fewer"
                    return@setOnClickListener
                }
                val saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                saveBtn.isEnabled = false
                user.updateProfile(userProfileChangeRequest { displayName = newName })
                    .addOnSuccessListener {
                        if (isFinishing || isDestroyed) return@addOnSuccessListener
                        repository.upsertUserProfile(user.uid, newName)
                        namePromptPrefs.edit().putBoolean("prompted_name_${user.uid}", true).apply()
                        if (::accountSubtitleText.isInitialized) {
                            accountSubtitleText.text = buildAccountSubtitle()
                        }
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

    private fun loadProfilePhoto(imageView: ImageView, photoUri: Uri) {
        val photoAddress = photoUri.toString()
        if (!photoAddress.startsWith("https://", ignoreCase = true)) return
        imageView.tag = photoAddress
        profilePhotoLoad = profilePhotoExecutor.submit {
            val bitmap = runCatching {
                URL(photoAddress).openConnection().apply {
                    connectTimeout = 5_000
                    readTimeout = 5_000
                }.getInputStream().use { stream -> BitmapFactory.decodeStream(stream) }
            }.getOrNull()

            imageView.post {
                if (!isFinishing && !isDestroyed &&
                    imageView.tag == photoAddress && bitmap != null
                ) {
                    imageView.clearColorFilter()
                    imageView.setPadding(0, 0, 0, 0)
                    imageView.scaleType = ImageView.ScaleType.CENTER_CROP
                    imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    override fun onDestroy() {
        profilePhotoLoad?.cancel(true)
        profilePhotoExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun createScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvas)
        }
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(36), dp(22), dp(32))
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                dp(22) + insets.left,
                dp(18) + insets.top,
                dp(22) + insets.right,
                dp(32) + insets.bottom
            )
            windowInsets
        }

        val pageHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pageHeading.addView(label("Your groups", 30f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val profileImage = ImageView(this).apply {
            contentDescription = "Google account menu"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(9), dp(9), dp(9), dp(9))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(231, 240, 234))
                setStroke(dp(1), line)
            }
            clipToOutline = true
            setImageDrawable(
                ExpenseSubcategories.iconDrawable(
                    "M12,12A4,4 0 1,1 12,4A4,4 0 0,1 12,12ZM5,20A7,7 0 0,1 19,20",
                    green
                )
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { image ->
                val user = FirebaseAuth.getInstance().currentUser
                val shownName = user?.displayName?.trim()?.takeIf { it.isNotBlank() }
                    ?: user?.email?.substringBefore('@').orEmpty()
                PopupMenu(this@MainActivity, image).apply {
                    if (shownName.isNotBlank()) {
                        menu.add(shownName).isEnabled = false
                    }
                    menu.add("Edit my name").setOnMenuItemClickListener {
                        showEditDisplayNameDialog(isOnboarding = false)
                        true
                    }
                    menu.add("Sign out").setOnMenuItemClickListener {
                        signOut()
                        true
                    }
                }.show()
            }
        }
        pageHeading.addView(profileImage, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginStart = dp(12)
            topMargin = dp(4)
        })
        FirebaseAuth.getInstance().currentUser?.photoUrl?.let { photoUrl ->
            loadProfilePhoto(profileImage, photoUrl)
        }
        content.addView(pageHeading)
        accountSubtitleText = label(buildAccountSubtitle(), 14f, muted, false)
        content.addView(accountSubtitleText, margins(bottom = 24))

        val welcomeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(19), dp(20), dp(19))
            background = rounded(green, 22)
        }
        welcomeCard.addView(label("A little more clarity.", 21f, Color.WHITE, true))
        welcomeCard.addView(label("Create a group for a trip, home, or anything you share.", 13f,
            Color.rgb(216, 232, 220), false).apply {
            setPadding(0, dp(7), 0, 0)
        })
        content.addView(welcomeCard, margins(bottom = 24))

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(label("Your groups", 19f, ink, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heading.addView(label("TOTAL SPEND", 10f, muted, true))
        content.addView(heading, margins(bottom = 12))

        groupList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(groupList)

        content.addView(Button(this).apply {
            text = "+   Create a group"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(green, 15)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { showCreateGroupDialog() }
        }, margins(top = 16))

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun showLoadingGroups() {
        groupList.removeAllViews()
        val loading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(25), dp(18), dp(25))
            background = rounded(Color.WHITE, 20, line)
        }
        loading.addView(label("Loading groups…", 14f, muted, false))
        groupList.addView(loading)
    }

    private fun refreshGroups() {
        val currentUser = FirebaseAuth.getInstance().currentUser ?: return
        val monthPrefix = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        repository.getGroups(monthPrefix, currentUser.uid, currentUser.email) { result ->
            if (isFinishing || isDestroyed) return@getGroups
            groupList.removeAllViews()
            result.onSuccess { groups ->
                if (groups.isEmpty()) {
                    val empty = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(18), dp(25), dp(18), dp(25))
                        background = rounded(Color.WHITE, 20, line)
                    }
                    empty.addView(label("No groups yet", 16f, ink, true))
                    empty.addView(label("Create your first group to start tracking expenses.", 13f, muted, false).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(6), 0, 0)
                    })
                    groupList.addView(empty)
                } else {
                    groups.forEach { group ->
                        groupList.addView(groupRow(group), margins(bottom = 10))
                    }
                }
            }.onFailure { error ->
                Log.w("MainActivity", "Could not load groups from Firestore", error)
                val failed = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(18), dp(22), dp(18), dp(22))
                    background = rounded(Color.WHITE, 20, line)
                }
                failed.addView(label("Couldn't load groups", 15f, ink, true))
                failed.addView(label("Check your Firestore connection and security rules, then try again.", 12f, muted, false).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                })
                groupList.addView(failed)
            }
        }
    }

    private fun groupRow(group: ExpenseGroup): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = rounded(Color.WHITE, 19, line)
            isClickable = true
            isFocusable = true
        }
        val badge = TextView(this).apply {
            text = group.name.trim().take(1).uppercase(Locale.getDefault()).ifBlank { "G" }
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(green)
            background = rounded(Color.rgb(231, 240, 234), 14)
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(48), dp(48)))

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), 0, dp(8), 0)
        }
        details.addView(label(group.name, 16f, ink, true))
        val countLabel = buildString {
            append(if (group.expenseCount == 1) "1 expense" else "${group.expenseCount} expenses")
            if (group.isMultiFamily) append(" · Multi-family")
        }
        details.addView(label(countLabel, 12f, muted, false).apply {
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val amount = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        amount.addView(
            label("₹${formatAmount(group.monthlyTotal)}", 14f, ink, true).apply {
                gravity = Gravity.END
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        )
        amount.addView(
            label("all time", 11f, muted, false).apply {
                gravity = Gravity.END
                setPadding(0, dp(3), 0, 0)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        )
        row.addView(amount)
        row.setOnClickListener {
            startActivity(Intent(this, GroupExpensesActivity::class.java)
                .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, group.id))
        }
        return row
    }

    private fun showCreateGroupDialog() {
        val nameInput = EditText(this).apply {
            hint = "Group name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(247, 249, 247), 14, line)
        }
        val multiFamilyCheck = CheckBox(this).apply {
            text = "Multi-family group"
            textSize = 14f
            setTextColor(ink)
            buttonTintList = android.content.res.ColorStateList.valueOf(green)
        }
        val multiFamilyHint = label(
            "Group members into families with custom share ratios (e.g. 2:5:4).",
            12f,
            muted,
            false
        ).apply {
            setPadding(dp(32), 0, 0, 0)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, matchWrap())
            addView(multiFamilyCheck, margins(top = 12))
            addView(multiFamilyHint, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Create a group")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", null)
            .create()
        dialog.setOnShowListener {
            val createButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            createButton.setOnClickListener {
                val name = nameInput.text.toString().trim()
                if (name.isBlank()) {
                    nameInput.error = "Enter a group name"
                } else {
                    val currentUser = FirebaseAuth.getInstance().currentUser
                    if (currentUser == null) {
                        nameInput.error = "Please sign in again"
                        return@setOnClickListener
                    }
                    createButton.isEnabled = false
                    repository.createGroup(
                        name = name,
                        ownerUid = currentUser.uid,
                        ownerName = currentUser.displayName,
                        ownerEmail = currentUser.email,
                        isMultiFamily = multiFamilyCheck.isChecked
                    ) { result ->
                        if (isFinishing || isDestroyed) return@createGroup
                        result.onSuccess {
                            dialog.dismiss()
                            refreshGroups()
                        }.onFailure { error ->
                            createButton.isEnabled = true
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
            }
        }
        dialog.show()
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

    private fun formatAmount(amount: Double): String =
        String.format(Locale.getDefault(), "%,.2f", amount)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun matchWrap() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun margins(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(left), dp(top), dp(right), dp(bottom))
        }

}
