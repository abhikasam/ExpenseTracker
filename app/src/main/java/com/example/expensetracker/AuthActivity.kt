package com.example.expensetracker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingOtpEmail: String? = null
    private var resendSecondsLeft = 0
    private var resendLinkView: TextView? = null
    private var emailInputView: EditText? = null
    private var otpInputView: EditText? = null
    private var otpActionBtn: Button? = null
    private val cooldownRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            if (resendSecondsLeft > 0) {
                resendSecondsLeft--
                updateResendLabel()
                if (resendSecondsLeft > 0) {
                    mainHandler.postDelayed(this, 1000L)
                }
            }
        }
    }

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
            "Sign in with Google or a 6-digit email code.",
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

        val dividerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val leftLine = View(this).apply { setBackgroundColor(line) }
        val rightLine = View(this).apply { setBackgroundColor(line) }
        dividerRow.addView(leftLine, LinearLayout.LayoutParams(0, dp(1), 1f))
        dividerRow.addView(
            label("OR", 11f, muted, true).apply {
                setPadding(dp(12), 0, dp(12), 0)
            }
        )
        dividerRow.addView(rightLine, LinearLayout.LayoutParams(0, dp(1), 1f))
        content.addView(dividerRow, margins(top = 20, bottom = 18))

        val otpCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(Color.WHITE, 18, line)
        }
        val activeOtpEmail = pendingOtpEmail
        if (activeOtpEmail.isNullOrBlank()) {
            otpCard.addView(label("Sign in with email code", 15f, ink, true), margins(bottom = 4))
            otpCard.addView(
                label("We'll send a 6-digit OTP to your email address.", 12.5f, muted, false),
                margins(bottom = 12)
            )
            emailInputView = EditText(this).apply {
                hint = "you@example.com"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                isSingleLine = true
                textSize = 15f
                setTextColor(ink)
                setHintTextColor(muted)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(Color.rgb(247, 249, 247), 12, line)
            }
            otpInputView = null
            resendLinkView = null
            otpCard.addView(emailInputView, margins(bottom = 12))
            otpActionBtn = Button(this).apply {
                text = "Send 6-digit code"
                isAllCaps = false
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(green, 12)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                setOnClickListener { requestEmailOtp() }
            }
            otpCard.addView(otpActionBtn, matchWrap())
        } else {
            otpCard.addView(label("Enter 6-digit code", 15f, ink, true), margins(bottom = 4))
            otpCard.addView(
                label("Sent to $activeOtpEmail", 12.5f, muted, false),
                margins(bottom = 12)
            )
            emailInputView = null
            otpInputView = EditText(this).apply {
                hint = "000000"
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(6))
                isSingleLine = true
                gravity = Gravity.CENTER
                textSize = 22f
                letterSpacing = 0.25f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setHintTextColor(Color.rgb(180, 190, 185))
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = rounded(Color.rgb(247, 249, 247), 12, line)
            }
            otpCard.addView(otpInputView, margins(bottom = 12))
            otpActionBtn = Button(this).apply {
                text = "Verify & sign in"
                isAllCaps = false
                textSize = 15f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = rounded(green, 12)
                setPadding(dp(12), dp(9), dp(12), dp(9))
                setOnClickListener { verifyEmailOtp(activeOtpEmail) }
            }
            otpCard.addView(otpActionBtn, margins(bottom = 10))

            val linksRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            resendLinkView = TextView(this).apply {
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(4), dp(4), dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (resendSecondsLeft <= 0) {
                        sendOtpTo(activeOtpEmail)
                    }
                }
            }
            updateResendLabel()
            linksRow.addView(resendLinkView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            linksRow.addView(TextView(this).apply {
                text = "Change email"
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(muted)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    pendingOtpEmail = null
                    stopResendTimer()
                    showSignIn()
                }
            })
            otpCard.addView(linksRow, matchWrap())
        }
        content.addView(otpCard, matchWrap())

        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun requestEmailOtp() {
        val email = emailInputView?.text?.toString()?.trim()?.lowercase().orEmpty()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailInputView?.error = "Enter a valid email address"
            return
        }
        if (!EmailOtpClient.isConfigured(this)) {
            showSignIn(
                message = "Email OTP isn't configured yet. Paste your deployed EmailOtpAuth.gs URL into strings.xml (email_otp_url).",
                messageIsError = true
            )
            emailInputView?.setText(email)
            return
        }
        sendOtpTo(email)
    }

    private fun sendOtpTo(email: String) {
        otpActionBtn?.isEnabled = false
        setGoogleButtonEnabled(false)
        EmailOtpClient.sendOtp(this, email) { result ->
            if (isFinishing || isDestroyed) return@sendOtp
            otpActionBtn?.isEnabled = true
            setGoogleButtonEnabled(true)
            result.onSuccess { cooldownSeconds ->
                pendingOtpEmail = email
                startResendTimer(cooldownSeconds)
                showSignIn(
                    message = "6-digit code sent to $email. Check your inbox (and spam folder).",
                    messageIsError = false
                )
            }.onFailure { error ->
                Log.w("AuthActivity", "Send email OTP failed", error)
                showSignIn(
                    message = error.message ?: "Couldn't send the sign-in code. Please try again.",
                    messageIsError = true
                )
                emailInputView?.setText(email)
            }
        }
    }

    private fun verifyEmailOtp(email: String) {
        val code = otpInputView?.text?.toString()?.trim().orEmpty()
        if (!Regex("^\\d{6}$").matches(code)) {
            otpInputView?.error = "Enter the 6-digit code"
            return
        }
        otpActionBtn?.isEnabled = false
        setGoogleButtonEnabled(false)
        EmailOtpClient.verifyOtp(this, email, code) { result ->
            if (isFinishing || isDestroyed) return@verifyOtp
            result.onSuccess { customToken ->
                auth.signInWithCustomToken(customToken).addOnCompleteListener { authTask ->
                    if (isFinishing || isDestroyed) return@addOnCompleteListener
                    if (!authTask.isSuccessful) {
                        Log.w("AuthActivity", "Custom token sign-in failed: ${authErrorCode(authTask.exception)}", authTask.exception)
                        otpActionBtn?.isEnabled = true
                        setGoogleButtonEnabled(true)
                        showSignIn(
                            message = friendlyAuthMessage(authTask.exception),
                            messageIsError = true
                        )
                        return@addOnCompleteListener
                    }
                    stopResendTimer()
                    pendingOtpEmail = null
                    val signedInUser = auth.currentUser
                    if (signedInUser == null) {
                        showSignIn("Sign-in didn't return an account. Please try again.")
                        return@addOnCompleteListener
                    }
                    // Refresh user profile and ID token so email & email_verified claims from the server are loaded.
                    signedInUser.reload().addOnCompleteListener { reloadTask ->
                        if (isFinishing || isDestroyed) return@addOnCompleteListener
                        val refreshed = auth.currentUser ?: signedInUser
                        if (!reloadTask.isSuccessful) {
                            Log.w("AuthActivity", "Reload after OTP sign-in failed", reloadTask.exception)
                        }
                        refreshed.getIdToken(true).addOnCompleteListener {
                            if (isFinishing || isDestroyed) return@addOnCompleteListener
                            if (refreshed.isEmailVerified) {
                                openGroups()
                            } else {
                                auth.signOut()
                                showSignIn(
                                    message = "Signed in, but Firebase didn't mark $email as verified. Check EmailOtpAuth.gs logs and try again.",
                                    messageIsError = true
                                )
                            }
                        }
                    }
                }
            }.onFailure { error ->
                Log.w("AuthActivity", "Verify email OTP failed", error)
                otpActionBtn?.isEnabled = true
                setGoogleButtonEnabled(true)
                showSignIn(
                    message = error.message ?: "Couldn't verify the code. Please try again.",
                    messageIsError = true
                )
            }
        }
    }

    private fun startResendTimer(seconds: Int) {
        stopResendTimer()
        resendSecondsLeft = seconds.coerceAtLeast(15)
        updateResendLabel()
        mainHandler.postDelayed(cooldownRunnable, 1000L)
    }

    private fun stopResendTimer() {
        mainHandler.removeCallbacks(cooldownRunnable)
        resendSecondsLeft = 0
    }

    private fun updateResendLabel() {
        val link = resendLinkView ?: return
        if (resendSecondsLeft > 0) {
            link.text = "Resend in ${resendSecondsLeft}s"
            link.setTextColor(muted)
            link.isEnabled = false
        } else {
            link.text = "Resend code"
            link.setTextColor(green)
            link.isEnabled = true
        }
    }

    override fun onDestroy() {
        stopResendTimer()
        super.onDestroy()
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
