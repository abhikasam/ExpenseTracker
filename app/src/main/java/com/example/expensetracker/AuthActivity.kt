package com.example.expensetracker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider

class AuthActivity : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private var addGoogleAccountAction: Button? = null
    private var pendingSignInAfterAddAccount = false

    private val addAccountLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (isFinishing || isDestroyed) return@registerForActivityResult
        if (pendingSignInAfterAddAccount) {
            pendingSignInAfterAddAccount = false
            if (result.resultCode == RESULT_OK) {
                showSignIn(
                    message = "Google account added — tap Continue with Google to sign in.",
                    messageIsError = false
                )
                beginAddGoogleAccount()
            } else {
                showSignIn(
                    message = "Add a Google account on this device, then tap Continue with Google.",
                    messageIsError = false,
                    showAddAccountButton = true
                )
            }
        }
    }

    private val ink = Color.rgb(32, 47, 43)
    private val muted = Color.rgb(111, 126, 120)
    private val green = Color.rgb(40, 92, 73)
    private val canvas = Color.rgb(246, 248, 246)
    private val line = Color.rgb(229, 235, 231)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = FirebaseAuth.getInstance()
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            auth.useEmulator("10.0.2.2", 9099)
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val currentUser = auth.currentUser
        if (currentUser == null) {
            showSignIn()
        } else {
            currentUser.reload().addOnCompleteListener { result ->
                if (result.isSuccessful) {
                    handleSignedInUser(auth.currentUser)
                } else {
                    Log.w("AuthActivity", "Could not restore account: ${authErrorCode(result.exception)}", result.exception)
                    auth.signOut()
                    showSignIn(friendlyAuthMessage(result.exception))
                }
            }
        }
    }

    private fun showSignIn(
        message: String? = null,
        messageIsError: Boolean = true,
        showAddAccountButton: Boolean = false
    ) {
        val root = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(canvas)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(34), dp(28), dp(28))
        }

        content.addView(label("EXPENSE TRACKER", 12f, muted, true).apply {
            gravity = Gravity.CENTER
        })
        content.addView(label("Welcome back", 29f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(6))
        })
        content.addView(label(
            "Sign in with Google to see your expense groups.",
            14f,
            muted,
            false
        ).apply {
            gravity = Gravity.CENTER
        }, margins(bottom = 24))

        if (message != null) {
            content.addView(label(
                message,
                13f,
                if (messageIsError) Color.rgb(168, 48, 55) else green,
                false
            ).apply { gravity = Gravity.CENTER }, margins(bottom = 16))
        }

        if (showAddAccountButton) {
            val openAddAccountButton = Button(this).apply {
                text = "Add Google account"
                isAllCaps = false
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(green, 14)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener { openDeviceAddGoogleAccount() }
            }
            content.addView(openAddAccountButton, margins(bottom = 10))
        }

        addGoogleAccountAction = Button(this).apply {
            text = "Continue with Google"
            isAllCaps = false
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.WHITE, 14, line)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { beginAddGoogleAccount() }
        }
        content.addView(addGoogleAccountAction, matchWrap())

        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun openDeviceAddGoogleAccount() {
        val candidates = listOf(
            Intent(Settings.ACTION_ADD_ACCOUNT).apply {
                putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
            },
            Intent(Settings.ACTION_ADD_ACCOUNT),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                pendingSignInAfterAddAccount = true
                addAccountLauncher.launch(intent)
                return
            } catch (error: ActivityNotFoundException) {
                Log.w("AuthActivity", "Device cannot handle ${intent.action}", error)
            }
        }
        pendingSignInAfterAddAccount = false
        showSignIn(
            message = "Open Android Settings → Accounts to add a Google account, then try again.",
            messageIsError = true,
            showAddAccountButton = false
        )
    }

    private fun beginAddGoogleAccount() {
        val webClientIdResource = resources.getIdentifier(
            "default_web_client_id",
            "string",
            packageName
        )
        if (webClientIdResource == 0) {
            showSignIn(
                "Google sign-in isn't configured for this app. Enable Google in Firebase Authentication and download the updated google-services.json."
            )
            return
        }
        setGoogleButtonEnabled(false)
        beginExplicitGoogleSignIn(getString(webClientIdResource))
    }

    private fun beginExplicitGoogleSignIn(webClientId: String) {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()

        CredentialManager.create(this).getCredentialAsync(
            this,
            request,
            CancellationSignal(),
            ContextCompat.getMainExecutor(this),
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    handleGoogleCredential(result)
                }

                override fun onError(error: GetCredentialException) {
                    if (isFinishing || isDestroyed) return
                    if (error is GetCredentialCancellationException) {
                        setGoogleButtonEnabled(true)
                        return
                    }
                    Log.w("AuthActivity", "Google account picker failed: ${error.type}", error)
                    if (error is NoCredentialException) {
                        showSignIn(
                            message = "No Google account is signed in on this device. Add a Google account to continue.",
                            messageIsError = true,
                            showAddAccountButton = true
                        )
                    } else {
                        showSignIn(
                            message = "Google couldn't open account sign-in. Check Google Play services or add a Google account and try again.",
                            messageIsError = true,
                            showAddAccountButton = true
                        )
                    }
                }
            }
        )
    }

    private fun handleGoogleCredential(result: GetCredentialResponse) {
        val credential = result.credential
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            Log.w("AuthActivity", "Google returned an unsupported credential type: ${credential.type}")
            showSignIn("Google didn't return a usable account. Please try again.")
            return
        }

        try {
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            signInWithGoogle(googleCredential.idToken)
        } catch (error: Exception) {
            Log.w("AuthActivity", "Could not parse Google credential.", error)
            showSignIn("Google sign-in couldn't read the selected account. Please try again.")
        }
    }

    private fun signInWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential).addOnCompleteListener { task ->
            if (!task.isSuccessful) {
                Log.w("AuthActivity", "Firebase Google sign-in failed: ${authErrorCode(task.exception)}", task.exception)
                showSignIn(friendlyAuthMessage(task.exception))
                return@addOnCompleteListener
            }
            handleSignedInUser(auth.currentUser)
        }
    }

    private fun handleSignedInUser(user: FirebaseUser?) {
        if (user == null) {
            showSignIn("Google sign-in didn't return an account. Please try again.")
        } else if (user.isEmailVerified) {
            openGroups()
        } else {
            auth.signOut()
            showSignIn("Google couldn't verify this account's email. Choose another Google account.")
        }
    }

    private fun friendlyAuthMessage(error: Exception?): String {
        val code = authErrorCode(error)
        val details = error?.message.orEmpty().uppercase()
        return when {
            code.contains("CONFIGURATION_NOT_FOUND") || details.contains("CONFIGURATION_NOT_FOUND") ||
                code.contains("OPERATION_NOT_ALLOWED") ->
                "Google sign-in isn't enabled for this Firebase project. Enable the Google provider in Firebase Authentication."
            code.contains("INVALID_API_KEY") || code.contains("APP_NOT_AUTHORIZED") ->
                "This app isn't connected to Firebase correctly. Check its Firebase app configuration."
            code.contains("ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL") ->
                "This email already has a different sign-in method. Contact the app administrator to link it."
            code.contains("NETWORK_REQUEST_FAILED") || error is FirebaseNetworkException ->
                "Couldn't connect. Check your internet connection and try again."
            code.contains("TOO_MANY_REQUESTS") || code.contains("QUOTA_EXCEEDED") ->
                "There have been too many attempts. Wait a little while, then try again."
            else -> "Google sign-in couldn't complete. Check that Google is enabled in Firebase Authentication and try again."
        }
    }

    private fun authErrorCode(error: Exception?): String =
        (error as? FirebaseAuthException)?.errorCode?.uppercase().orEmpty()

    private fun setGoogleButtonEnabled(enabled: Boolean) {
        addGoogleAccountAction?.isEnabled = enabled
    }

    private fun openGroups() {
        startActivity(android.content.Intent(this, MainActivity::class.java))
        finish()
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
