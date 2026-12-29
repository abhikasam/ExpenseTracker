package com.example.expensetracker

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var database: ExpenseDatabase
    private lateinit var groupList: LinearLayout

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
        startActivity(android.content.Intent(this, AuthActivity::class.java))
        finish()
        return false
    }

    private fun signOut() {
        FirebaseAuth.getInstance().signOut()
        startActivity(android.content.Intent(this, AuthActivity::class.java))
        finish()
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
        topBar.addView(label("EXPENSE TRACKER", 12f, muted, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(TextView(this).apply {
            text = "Sign out"
            textSize = 13f
            setTextColor(green)
            isClickable = true
            isFocusable = true
            setPadding(dp(8), dp(6), 0, dp(6))
            setOnClickListener { signOut() }
        })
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
            startActivity(android.content.Intent(this, GroupExpensesActivity::class.java)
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
                    val ownerUid = FirebaseAuth.getInstance().currentUser?.uid
                    if (ownerUid == null) return@setOnClickListener
                    val groupId = database.createGroup(name, ownerUid)
                    refreshGroups()
                    dialog.dismiss()
                    startActivity(android.content.Intent(this, GroupExpensesActivity::class.java)
                        .putExtra(GroupExpensesActivity.EXTRA_GROUP_ID, groupId))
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
