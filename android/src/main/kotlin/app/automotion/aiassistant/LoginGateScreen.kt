package app.automotion.aiassistant

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.automotion.platform.BackHandler
import app.automotion.ui.adaptive.AppLogo
import app.automotion.ui.theme.Am
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginGateScreen(
    activity: Activity,
    authClient: FirebaseAuthClient,
    onAuthenticated: (AuthUserSession) -> Unit,
    externalNotice: String = "",
    externalIsError: Boolean = false,
    externalBusy: Boolean = false,
    verifyTriggerTick: Int = 0,
    onClearExternalNotice: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var nameText by remember { mutableStateOf("") }
    var emailText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var statusIsError by remember { mutableStateOf(false) }
    var pendingVerification by remember { mutableStateOf(authClient.savedPendingVerification()) }
    var resendCooldownSec by remember { mutableIntStateOf(0) }
    val savedCredentials = remember(pendingVerification, tab) { authClient.loadSavedCredentials() }
    var saveToVault by remember { mutableStateOf(true) }
    val busyNow = loading || externalBusy

    val lifecycleOwner = LocalLifecycleOwner.current

    BackHandler(enabled = pendingVerification != null) {
        statusText = "Verify ${pendingVerification?.email.orEmpty()} or tap 'Sign Out / Change Email' below."
        statusIsError = true
    }

    LaunchedEffect(externalNotice, externalIsError) {
        if (externalNotice.isNotBlank()) {
            statusText = externalNotice
            statusIsError = externalIsError
        }
    }

    LaunchedEffect(verifyTriggerTick) {
        if (verifyTriggerTick > 0) {
            val pending = pendingVerification
            if (pending != null && !busyNow) {
                loading = true
                val res = authClient.completeVerifiedSignIn(pending, silent = false)
                loading = false
                res.onSuccess { session ->
                    if (saveToVault && session.authProvider == "password" && passwordText.isNotBlank()) {
                        authClient.saveVaultCredential(session.email.ifBlank { emailText.trim() }, passwordText, session.displayName)
                    }
                    pendingVerification = null
                    onClearExternalNotice()
                    onAuthenticated(session)
                }.onFailure { err ->
                    if (err is ExpiredSessionException) {
                        pendingVerification = null
                        tab = 0
                    }
                    statusText = err.message ?: "Email not verified yet."
                    statusIsError = true
                }
            } else if (pending == null) {
                statusText = "Verified! Log in below to open AutoMotion."
                statusIsError = false
            }
        }
    }

    LaunchedEffect(pendingVerification?.sentAtEpochMs) {
        val sentAt = pendingVerification?.sentAtEpochMs ?: return@LaunchedEffect
        val elapsedSec = ((System.currentTimeMillis() - sentAt) / 1000L).toInt().coerceAtLeast(0)
        resendCooldownSec = (60 - elapsedSec).coerceAtLeast(0)
        while (resendCooldownSec > 0) {
            delay(1000L)
            resendCooldownSec--
        }
    }

    DisposableEffect(lifecycleOwner, pendingVerification) {
        val pending = pendingVerification
        if (pending == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME && !loading && !externalBusy) {
                    scope.launch {
                        loading = true
                        val res = authClient.completeVerifiedSignIn(pending, silent = true)
                        loading = false
                        res.onSuccess { session ->
                            if (saveToVault && session.authProvider == "password" && passwordText.isNotBlank()) {
                                authClient.saveVaultCredential(session.email.ifBlank { emailText.trim() }, passwordText, session.displayName)
                            }
                            pendingVerification = null
                            onClearExternalNotice()
                            onAuthenticated(session)
                        }.onFailure { err ->
                            if (err is ExpiredSessionException) {
                                pendingVerification = null
                                tab = 0
                                statusText = err.message.orEmpty()
                                statusIsError = true
                            }
                        }
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Am.HomeBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 430.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val liveBrand = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
            AppLogo(72.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    liveBrand.appName,
                    color = Am.HomeInk,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (pendingVerification != null) {
                        "Verify your email address to activate your workspace."
                    } else {
                        "Log in with Email or Google to open your workspace."
                    },
                    color = Am.HomeDim,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Am.Card)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val pending = pendingVerification
                if (pending != null) {
                    Text(
                        "Email Verification Required",
                        color = Am.HomeInk,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Verification link sent to:",
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, Am.HomeAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            pending.email,
                            color = Am.HomeAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        "1. Open Gmail (or your email app) and check your Primary Inbox for the verification email from ${liveBrand.appName}.\n2. Tap the verification link inside the email.\n3. Return here and tap 'I Have Verified — Continue'.",
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (busyNow) Am.HomeLine else Am.HomeAccent)
                            .clickable(enabled = !busyNow) {
                                loading = true
                                statusText = ""
                                statusIsError = false
                                scope.launch {
                                    val res = authClient.completeVerifiedSignIn(pending, silent = false)
                                    loading = false
                                    res.onSuccess { session ->
                                        pendingVerification = null
                                        onClearExternalNotice()
                                        onAuthenticated(session)
                                    }.onFailure { err ->
                                        if (err is ExpiredSessionException) {
                                            pendingVerification = null
                                            tab = 0
                                        }
                                        statusText = err.message ?: "Email not verified yet. Please click the verification link in your inbox."
                                        statusIsError = true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busyNow) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text(
                                "I Have Verified — Continue",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                .clickable { openEmailInboxApp(activity) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Open Email App", color = Am.HomeInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                .clickable(enabled = !loading && resendCooldownSec == 0) {
                                    loading = true
                                    statusText = ""
                                    scope.launch {
                                        val res = authClient.resendVerificationEmail(pending)
                                        loading = false
                                        res.onSuccess { updated ->
                                            pendingVerification = updated
                                            statusText = "Verification link re-sent to ${updated.email}. Check your Primary Inbox."
                                            statusIsError = false
                                        }.onFailure { err ->
                                            statusText = err.message ?: "Could not resend verification email."
                                            statusIsError = true
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (resendCooldownSec > 0) "Resend (${resendCooldownSec}s)" else "Resend Verification Link",
                                color = if (resendCooldownSec > 0) Am.HomeDim else Am.HomeAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !loading) {
                                scope.launch {
                                    authClient.clearPendingVerification()
                                    authClient.signOut()
                                    pendingVerification = null
                                    statusText = ""
                                    statusIsError = false
                                }
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Sign Out / Change Email",
                            color = Am.HomeDim,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Am.HomeBg)
                            .padding(4.dp),
                    ) {
                        ModeTab("Log In", tab == 0, Modifier.weight(1f)) {
                            tab = 0
                            statusText = ""
                        }
                        ModeTab("Sign Up", tab == 1, Modifier.weight(1f)) {
                            tab = 1
                            statusText = ""
                        }
                    }

                    if (tab == 0 && savedCredentials.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Saved Passwords (Keystore Vault)",
                                color = Am.HomeDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                savedCredentials.forEach { cred ->
                                    val selected = emailText.trim().equals(cred.email, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) Am.HomeAccent.copy(alpha = 0.16f) else Am.HomeBg)
                                            .border(
                                                1.dp,
                                                if (selected) Am.HomeAccent else Am.HomeLine.copy(alpha = 0.6f),
                                                RoundedCornerShape(10.dp),
                                            )
                                            .clickable(enabled = !loading) {
                                                emailText = cred.email
                                                passwordText = cred.password
                                                statusText = "Filled saved credentials for ${cred.email}"
                                                statusIsError = false
                                            }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Am.HomeAccent.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                cred.email.firstOrNull()?.uppercaseChar()?.toString() ?: "A",
                                                color = Am.HomeAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Text(
                                            cred.email,
                                            color = Am.HomeInk,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (tab == 1) {
                        LoginInput(
                            value = nameText,
                            hint = "Full name",
                            onChange = { nameText = it },
                        )
                    }
                    LoginInput(
                        value = emailText,
                        hint = "Email address",
                        keyboardType = KeyboardType.Email,
                        onChange = { emailText = it },
                    )
                    LoginInput(
                        value = passwordText,
                        hint = if (tab == 1) "Password (min 6 characters)" else "Password",
                        password = !showPassword,
                        keyboardType = KeyboardType.Password,
                        trailingLabel = if (showPassword) "Hide" else "Show",
                        onTrailingClick = { showPassword = !showPassword },
                        onChange = { passwordText = it },
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !loading) { saveToVault = !saveToVault }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (saveToVault) Am.HomeAccent else Color.Transparent)
                                    .border(1.dp, if (saveToVault) Am.HomeAccent else Am.HomeDim, RoundedCornerShape(4.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (saveToVault) {
                                    Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                "Save password",
                                color = Am.HomeDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        if (tab == 0) {
                            Text(
                                "Forgot password?",
                                color = Am.HomeAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable(enabled = !loading) {
                                    loading = true
                                    statusText = ""
                                    scope.launch {
                                        val res = authClient.sendPasswordReset(emailText)
                                        loading = false
                                        res.onSuccess { msg ->
                                            statusText = msg
                                            statusIsError = false
                                        }.onFailure { err ->
                                            statusText = err.message ?: "Could not send reset email."
                                            statusIsError = true
                                        }
                                    }
                                },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (loading) Am.HomeLine else Am.HomeAccent)
                            .clickable(enabled = !loading) {
                                loading = true
                                statusText = ""
                                statusIsError = false
                                scope.launch {
                                    val res = if (tab == 1) {
                                        authClient.signUpWithEmail(emailText, passwordText, nameText)
                                    } else {
                                        authClient.signInWithEmail(emailText, passwordText)
                                    }
                                    loading = false
                                    res.onSuccess { outcome ->
                                        when (outcome) {
                                            is AuthActionOutcome.Authenticated -> {
                                                if (saveToVault && outcome.session.authProvider == "password" && passwordText.isNotBlank()) {
                                                    authClient.saveVaultCredential(
                                                        outcome.session.email.ifBlank { emailText.trim() },
                                                        passwordText,
                                                        outcome.session.displayName,
                                                    )
                                                }
                                                onAuthenticated(outcome.session)
                                            }
                                            is AuthActionOutcome.VerificationRequired -> {
                                                pendingVerification = outcome.pending
                                                statusText = outcome.notice
                                                statusIsError = false
                                            }
                                        }
                                    }.onFailure { err ->
                                        statusText = err.message ?: "Log in failed."
                                        statusIsError = true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text(
                                if (tab == 1) "Create Account & Verify Email" else "Log In",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.weight(1f).height(1.dp).background(Am.HomeLine.copy(alpha = 0.55f)))
                        Text("OR", color = Am.HomeDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.weight(1f).height(1.dp).background(Am.HomeLine.copy(alpha = 0.55f)))
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFDADCE0), RoundedCornerShape(14.dp))
                            .clickable(enabled = !loading) {
                                loading = true
                                statusText = ""
                                statusIsError = false
                                scope.launch {
                                    val res = authClient.signInWithGoogle(activity)
                                    loading = false
                                    res.onSuccess { session -> onAuthenticated(session) }
                                        .onFailure { err ->
                                            statusText = err.message ?: "Google Sign-In failed."
                                            statusIsError = true
                                        }
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        GoogleBadgeIcon(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Continue with Google",
                            color = Color(0xFF1F2937),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                if (statusText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (statusIsError) Color(0xFFEF4444).copy(alpha = 0.14f) else Color(0xFF10B981).copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(
                            statusText,
                            color = if (statusIsError) Color(0xFFDC2626) else Color(0xFF059669),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            val footerBrand = app.automotion.ui.home.AutoMotionUiSlots.liveBrand
            if (footerBrand.showBrandCredit && footerBrand.brandCredit.isNotBlank()) {
                Text(
                    footerBrand.brandCredit,
                    color = Am.HomeDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun openEmailInboxApp(activity: Activity) {
    val gmailIntent = activity.packageManager.getLaunchIntentForPackage("com.google.android.gm")
    if (gmailIntent != null && runCatching { activity.startActivity(gmailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
        return
    }
    val emailApp = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_EMAIL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { activity.startActivity(emailApp) }
}

@Composable
private fun ModeTab(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) Am.Card else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) Am.HomeInk else Am.HomeDim,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun LoginInput(
    value: String,
    hint: String,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingLabel: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(hint, color = Am.HomeDim, fontSize = 13.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Am.HomeInk, fontSize = 14.sp),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                cursorBrush = SolidColor(Am.HomeAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailingLabel != null && onTrailingClick != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                trailingLabel,
                color = Am.HomeAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable(onClick = onTrailingClick),
            )
        }
    }
}

@Composable
private fun GoogleBadgeIcon(modifier: Modifier) {
    Canvas(modifier.clip(CircleShape)) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.19f
        val pad = stroke * 0.6f
        val arcSize = Size(w - pad * 2f, h - pad * 2f)
        val topLeft = Offset(pad, pad)
        drawArc(Color(0xFFEA4335), 210f, 105f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFFFBBC05), 145f, 70f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF34A853), 40f, 110f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF4285F4), -12f, 56f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawLine(Color(0xFF4285F4), Offset(w * 0.52f, h * 0.5f), Offset(w - pad * 0.5f, h * 0.5f), stroke, StrokeCap.Butt)
    }
}
