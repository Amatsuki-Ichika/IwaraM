package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import io.github.amatsukiichika.iwaram.i18n.tr
import io.github.amatsukiichika.iwaram.ui.components.PressButton as Button
import io.github.amatsukiichika.iwaram.ui.components.PressIconButton as IconButton
import io.github.amatsukiichika.iwaram.ui.components.PressTextButton as TextButton

/**
 * Iwara 账号登录组件：首次使用引导的「登录 Iwara」步骤与「我的」页未登录态共用。
 *
 * 三块组成：[IwaraLoginHero] 头部人形图标（登录后原地换成账号首字母 + ✓ 角标）、
 * [IwaraLoginForm] 一张 M3 填充卡片（两条填充式输入框 + 错误提示条 + 实心主按钮）、
 * [IwaraAccountCard] 登录后的账号卡（头像 + 用户名 + 退出登录）。
 * 只接收状态与回调（busy / message / onSubmit / onLogout），不直接访问 ViewModel。
 */

/**
 * 头部图标：未登录是人形线性图标，已登录换成账号的实际头像（[AvatarImage]：没有头像地址时
 * 退回打包的默认头像），右下角 ✓ 角标弹一次。尺寸 96dp，供引导页与「我的」页居中使用。
 */
@Composable
internal fun IwaraLoginHero(
    signedIn: Boolean,
    avatarUrl: String?,
    username: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val switch by animateFloatAsState(
        targetValue = if (signedIn) 1f else 0f,
        animationSpec = tween(220, easing = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)),
        label = "loginHeroSwitch"
    )
    val check by animateFloatAsState(
        targetValue = if (signedIn) 1f else 0f,
        animationSpec = tween(
            durationMillis = 440,
            delayMillis = if (signedIn) 120 else 0,
            easing = CubicBezierEasing(0.2f, 1.35f, 0.4f, 1f)
        ),
        label = "loginHeroCheck"
    )
    Box(modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Outlined.Person,
            contentDescription = null,
            tint = cs.primary,
            modifier = Modifier
                .size(56.dp)
                .graphicsLayer {
                    alpha = 1f - switch
                    val s = 0.6f + 0.4f * (1f - switch)
                    scaleX = s
                    scaleY = s
                }
        )
        AvatarImage(
            url = avatarUrl,
            size = 88.dp,
            contentDescription = username,
            modifier = Modifier.graphicsLayer {
                alpha = switch
                val s = 0.6f + 0.4f * switch
                scaleX = s
                scaleY = s
            }
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(26.dp)
                .graphicsLayer {
                    alpha = check.coerceIn(0f, 1f)
                    scaleX = check
                    scaleY = check
                }
                .background(cs.primary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(14.dp))
        }
    }
}

/**
 * 登录表单：一张 M3 填充卡片装两条填充式输入框（聚焦 1.5dp 主色描边 + 6% 主色淡底）、
 * 错误提示条（error 16% 淡底）与实心主按钮（未填完禁用 38%；登录中 spinner + 文案流焦）。
 */
@Composable
internal fun IwaraLoginForm(
    busy: Boolean,
    message: String?,
    onSubmit: (email: String, password: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val passwordFocus = remember { FocusRequester() }
    val canSubmit = email.isNotBlank() && password.isNotEmpty() && !busy
    val submit = {
        if (canSubmit) {
            keyboard?.hide()
            focusManager.clearFocus()
            onSubmit(email.trim(), password)
        }
    }

    Card(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LoginField(
                value = email,
                onValueChange = { email = it },
                placeholder = tr("邮箱或用户名", "Email or username"),
                leadingIcon = Icons.Outlined.Person,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() })
            )
            LoginField(
                value = password,
                onValueChange = { password = it },
                placeholder = tr("密码", "Password"),
                leadingIcon = Icons.Filled.Lock,
                enabled = !busy,
                isPassword = true,
                passwordVisible = passwordVisible,
                onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
                focusRequester = passwordFocus,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit() })
            )
            LoginErrorSlot(message)
            val cs = MaterialTheme.colorScheme
            val contentColor = if (busy || canSubmit) cs.onPrimary else cs.onPrimary.copy(alpha = 0.38f)
            Button(
                onClick = { submit() },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                contentPadding = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                    disabledContainerColor = if (busy) cs.primary else cs.primary.copy(alpha = 0.38f),
                    disabledContentColor = contentColor
                )
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = contentColor,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                MotionText(
                    text = if (busy) tr("登录中…", "Signing in…") else tr("登录", "Sign in"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    animateWidth = true
                )
            }
        }
    }
}

/** 错误提示条：error 16% 淡底 + error 色文字与图标；出现时 220ms 下落淡入。 */
@Composable
private fun LoginErrorSlot(message: String?) {
    // 退场期间仍显示最后一条错误文案（message 变 null 时内容不立即清空）。
    // 普通数组当记忆槽：只写不观察，避免在组合期写 State。
    val lastMessage = remember { arrayOf("") }
    if (message != null) lastMessage[0] = message
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(220, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f))) +
            slideInVertically(
                animationSpec = tween(220, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)),
                initialOffsetY = { -it / 3 }
            ),
        exit = fadeOut(tween(120))
    ) {
        val cs = MaterialTheme.colorScheme
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cs.error.copy(alpha = 0.16f))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = cs.error,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = debugAwareErrorText(lastMessage[0]),
                color = cs.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun LoginField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisibility: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    // 字段底色：卡片（surfaceContainerHighest）向 onSurface 偏 6%，深浅主题各自成立
    //（深色更亮一档、浅色更暗一档）；聚焦再向主色混 6%。
    val restBg = lerp(cs.surfaceContainerHighest, cs.onSurface, 0.06f)
    val container by animateColorAsState(
        targetValue = if (focused) lerp(restBg, cs.primary, 0.06f) else restBg,
        animationSpec = tween(160),
        label = "loginFieldBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) cs.primary else Color.Transparent,
        animationSpec = tween(160),
        label = "loginFieldBorder"
    )
    val leadTint by animateColorAsState(
        targetValue = if (focused) cs.primary else cs.onSurfaceVariant,
        animationSpec = tween(160),
        label = "loginFieldLead"
    )
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(color = cs.onSurface, fontSize = 15.sp, lineHeight = 20.sp),
        cursorBrush = SolidColor(cs.primary),
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            // 占位文字同时也是读屏标签（填充式输入框没有单独的 label 参数）。
            .semantics { contentDescription = placeholder }
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.65f },
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(container)
                    .border(1.5.dp, borderColor, shape)
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    tint = leadTint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(9.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = cs.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            maxLines = 1
                        )
                    }
                    innerTextField()
                }
                if (isPassword && onTogglePasswordVisibility != null) {
                    IconButton(
                        onClick = onTogglePasswordVisibility,
                        enabled = enabled,
                        // 48dp 触控目标（字段高 52dp，放得下）。
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) {
                                tr("隐藏密码", "Hide password")
                            } else {
                                tr("显示密码", "Show password")
                            },
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    )
}

/** 登录后的账号卡：实际头像（无头像地址时退回默认头像）+ 用户名 + 退出登录。 */
@Composable
internal fun IwaraAccountCard(
    username: String,
    avatarUrl: String?,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Card(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarImage(url = avatarUrl, size = 42.dp, contentDescription = username)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = username.ifBlank { tr("已登录", "Signed in") },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
                Text(
                    text = tr("已登录 Iwara 账号", "Signed in to Iwara"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onLogout,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
                Text(tr("退出登录", "Sign out"))
            }
        }
    }
}
