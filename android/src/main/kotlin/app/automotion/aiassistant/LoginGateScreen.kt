package app.automotion.aiassistant

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import app.automotion.ui.adaptive.AppLogo
import app.automotion.ui.theme.Am
import kotlinx.coroutines.launch

@Composable
fun LoginGateScreen(
    activity: Activity,
    authClient: FirebaseAuthClient,
    onAuthenticated: (AuthUserSession) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var nameText by remember { mutableStateOf("") }
    var emailText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }
    var adminCodeText by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var statusIsError by remember { mutableStateOf(false) }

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
            AppLogo(72.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    AutoMotionLinks.BRAND_NAME,
                    color = Am.HomeInk,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Sign in with Google, Email, or a server-verified Admin Code to open your workspace.",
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
                if (tab != 2) {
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.weight(1f).height(1.dp).background(Am.HomeLine.copy(alpha = 0.55f)))
                        Text("OR EMAIL / ADMIN", color = Am.HomeDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.weight(1f).height(1.dp).background(Am.HomeLine.copy(alpha = 0.55f)))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Am.HomeBg)
                        .padding(4.dp),
                ) {
                    ModeTab("Sign In", tab == 0, Modifier.weight(1f)) {
                        tab = 0
                        statusText = ""
                    }
                    ModeTab("Sign Up", tab == 1, Modifier.weight(1f)) {
                        tab = 1
                        statusText = ""
                    }
                    ModeTab("Admin", tab == 2, Modifier.weight(1f)) {
                        tab = 2
                        statusText = ""
                    }
                }

                if (tab == 2) {
                    Text(
                        "Admin codes are verified strictly on the server over pinned HTTPS. No secret code is stored inside this app.",
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                    )
                    LoginInput(
                        value = adminCodeText,
                        hint = "Secret Admin Code",
                        password = !showPassword,
                        trailingLabel = if (showPassword) "Hide" else "Show",
                        onTrailingClick = { showPassword = !showPassword },
                        onChange = { adminCodeText = it },
                    )
                } else {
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
                    if (tab == 0) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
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
                                val res = when (tab) {
                                    2 -> authClient.signInWithAdminCode(adminCodeText)
                                    1 -> authClient.signUpWithEmail(emailText, passwordText, nameText)
                                    else -> authClient.signInWithEmail(emailText, passwordText)
                                }
                                loading = false
                                res.onSuccess { session -> onAuthenticated(session) }
                                    .onFailure { err ->
                                        statusText = err.message ?: "Sign-in failed."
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
                            when (tab) {
                                2 -> "Verify Admin Access"
                                1 -> "Create Account & Continue"
                                else -> "Sign In"
                            },
                            color = Color.White,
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

            Text(
                AutoMotionLinks.BRAND_CREDIT,
                color = Am.HomeDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
    }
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
