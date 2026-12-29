package com.example.expensetracker

import android.accounts.Account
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
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.firebase.auth.FirebaseAuth
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : AppCompatActivity() {
    private lateinit var database: ExpenseDatabase
    private lateinit var groupList: LinearLayout
    private val profilePhotoExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val workbookExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var profilePhotoLoad: Future<*>? = null
    private var pendingGroupName: String? = null

    private val driveAuthorizationLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val groupName = pendingGroupName ?: return@registerForActivityResult
            pendingGroupName = null
            if (result.resultCode != RESULT_OK) {
                showDriveMessage("Google Drive access wasn't granted. No group was created.")
                return@registerForActivityResult
            }

            runCatching {
                Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data)
            }.onSuccess { authorizationResult ->
                createGroupAndUpload(groupName, authorizationResult.accessToken)
            }.onFailure {
                showDriveMessage("Couldn't authorize Google Drive. Please try again.")
            }
        }

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!requireVerifiedSession()) return
        database = ExpenseDatabase(this)
        FirebaseAuth.getInstance().currentUser?.uid?.let(database::ensurePersonalGroup)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        createScreen()
        refreshGroups()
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
                    imageView.setImageBitmap(bitmap)
                }
            }
        }
    }

    override fun onDestroy() {
        profilePhotoLoad?.cancel(true)
        profilePhotoExecutor.shutdownNow()
        workbookExecutor.shutdownNow()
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
            setPadding(dp(22), dp(22), dp(22), dp(32))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))
        val profileImage = ImageView(this).apply {
            contentDescription = "Google account menu"
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(231, 240, 234))
                setStroke(dp(1), line)
            }
            clipToOutline = true
            setImageResource(android.R.drawable.ic_menu_myplaces)
            setColorFilter(green)
            isClickable = true
            isFocusable = true
            setOnClickListener { image ->
                PopupMenu(this@MainActivity, image).apply {
                    menu.add("Sign out").setOnMenuItemClickListener {
                        signOut()
                        true
                    }
                }.show()
            }
        }
        topBar.addView(profileImage, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginStart = dp(8)
            topMargin = dp(8)
        })
        FirebaseAuth.getInstance().currentUser?.photoUrl?.let { photoUrl ->
            loadProfilePhoto(profileImage, photoUrl)
        }
        content.addView(topBar)
        content.addView(label("Your groups", 30f, ink, true).apply {
            setPadding(0, dp(4), 0, dp(5))
        })
        content.addView(label("Keep shared expenses organized in one place.", 14f, muted, false),
            margins(bottom = 24))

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
        heading.addView(label("MONTHLY SPEND", 10f, muted, true))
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

    private fun refreshGroups() {
        val ownerUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val monthPrefix = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())
        val groups = database.getGroups(monthPrefix, ownerUid)
        groupList.removeAllViews()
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
        val countLabel = if (group.expenseCount == 1) "1 expense" else "${group.expenseCount} expenses"
        details.addView(label(countLabel, 12f, muted, false).apply {
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val amount = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        amount.addView(label("₹${formatAmount(group.monthlyTotal)}", 14f, ink, true))
        amount.addView(label("this month", 11f, muted, false).apply {
            setPadding(0, dp(3), 0, 0)
        })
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
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(Color.rgb(247, 249, 247), 14, line)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(nameInput, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Create a group")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                if (name.isBlank()) {
                    nameInput.error = "Enter a group name"
                } else {
                    dialog.dismiss()
                    requestDriveAccessAndCreateGroup(name)
                }
            }
        }
        dialog.show()
    }

    private fun requestDriveAccessAndCreateGroup(groupName: String) {
        val user = FirebaseAuth.getInstance().currentUser
        val email = user?.email
        if (user?.uid == null || email.isNullOrBlank()) {
            showDriveMessage("Please sign in with Google again before creating a group.")
            return
        }

        pendingGroupName = groupName
        val request = AuthorizationRequest.builder()
            .setAccount(Account(email, GOOGLE_ACCOUNT_TYPE))
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

        Identity.getAuthorizationClient(this).authorize(request)
            .addOnSuccessListener { authorizationResult ->
                if (authorizationResult.hasResolution()) {
                    val pendingIntent = authorizationResult.pendingIntent
                    if (pendingIntent == null) {
                        pendingGroupName = null
                        showDriveMessage("Google Drive needs permission, but couldn't open the consent screen.")
                    } else {
                        driveAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    }
                } else {
                    val name = pendingGroupName ?: return@addOnSuccessListener
                    pendingGroupName = null
                    createGroupAndUpload(name, authorizationResult.accessToken)
                }
            }
            .addOnFailureListener {
                pendingGroupName = null
                showDriveMessage("Couldn't authorize Google Drive. Check your connection and try again.")
            }
    }

    private fun createGroupAndUpload(groupName: String, accessToken: String?) {
        if (accessToken.isNullOrBlank()) {
            showDriveMessage("Google Drive didn't provide access. No group was created.")
            return
        }
        val ownerUid = FirebaseAuth.getInstance().currentUser?.uid
        if (ownerUid == null) {
            showDriveMessage("Please sign in again before creating a group.")
            return
        }

        try {
            database.createGroup(groupName, ownerUid)
        } catch (_: Exception) {
            showDriveMessage("Couldn't create the group. Please try again.")
            return
        }
        refreshGroups()
        showDriveMessage("Group created. Creating its Excel file in Google Drive…")

        workbookExecutor.execute {
            val uploadError = runCatching {
                DriveWorkbookUploader.createWorkbook(accessToken, groupName)
            }.exceptionOrNull()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (uploadError == null) {
                    showDriveMessage("Excel file saved to your Google Drive.")
                } else {
                    showDriveMessage("Group created, but its Excel file couldn't be saved. Check that Drive API is enabled and try again.")
                }
            }
        }
    }

    private fun showDriveMessage(message: String) {
        if (!isFinishing && !isDestroyed) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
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

    private companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
    }
}
