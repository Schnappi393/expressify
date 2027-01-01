@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.spotify.expressive.ui.login

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.spotify.expressive.data.SpotifyConfig
import com.spotify.expressive.data.settings.AppLanguage
import com.spotify.expressive.domain.repository.AuthError
import com.spotify.expressive.ui.i18n.LocalAppStrings
import com.spotify.expressive.ui.i18n.featureTexts
import com.spotify.expressive.ui.i18n.resolveAppLanguage
import com.spotify.expressive.ui.i18n.support
import kotlinx.coroutines.delay

/** Lesbare Höchstbreite auf Tablets und im Querformat. */
private val LOGIN_CONTENT_MAX_WIDTH = 640.dp

/**
 * Expressiver Login-Screen mit eigener Spotify Client-ID (kein fest codierter Entwickler-Schlüssel):
 * - Jeder Nutzer trägt einmalig seine eigene kostenlose Client-ID ein (PKCE ohne Client Secret)
 * - Integrierte 2-Minuten-Anleitung mit 1-Tipp-Kopier-Buttons für Redirect URI, Package Name & SHA-1
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    savedClientId: String,
    onLoginClick: (clientId: String) -> Unit,
    selectedLanguage: AppLanguage = AppLanguage.SYSTEM,
    onSelectLanguage: (AppLanguage) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    error: AuthError? = null,
    hasSharedContent: Boolean = false,
    onClientIdEdited: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val strings = LocalAppStrings.current
    val scrollState = rememberScrollState()
    val infiniteTransition = rememberInfiniteTransition(label = "loginBackgroundShapes")
    var languageMenuExpanded by remember { mutableStateOf(false) }

    var clientIdInput by rememberSaveable(savedClientId) { mutableStateOf(savedClientId) }
    val normalizedId = remember(clientIdInput) { SpotifyConfig.normalizeClientId(clientIdInput) }
    val isValidId = remember(normalizedId) { SpotifyConfig.isValidClientId(normalizedId) }
    val runtimeSha1 = remember(context) { SpotifyConfig.currentAppSigningSha1(context) }

    var guideExpanded by rememberSaveable(savedClientId) {
        mutableStateOf(!SpotifyConfig.isValidClientId(savedClientId))
    }
    // Eine Fehlermeldung gehört zur alten Eingabe und verschwindet deshalb, sobald sich die ID ändert.
    // Ist die ID vollständig, klappt die lange Anleitung zu, damit „Verbinden“ direkt darunter sichtbar wird.
    val updateClientId: (String) -> Unit = { input ->
        if (input != clientIdInput) {
            clientIdInput = input
            onClientIdEdited()
            if (SpotifyConfig.isValidClientId(input)) guideExpanded = false
        }
    }
    val connect: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onLoginClick(normalizedId)
    }
    var copiedFieldKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedFieldKey) {
        if (copiedFieldKey != null) {
            delay(2_000L)
            copiedFieldKey = null
        }
    }

    val copyToClipboard: (key: String, label: String, value: String) -> Unit = { key, label, value ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        copiedFieldKey = key
    }

    val openDashboard: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        val uri = SpotifyConfig.DEVELOPER_DASHBOARD_URL.toUri()
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }

    val primaryRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "primaryRotation",
    )
    val secondaryRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "secondaryRotation",
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )

    val buttonInteraction = remember { MutableInteractionSource() }
    val isButtonPressed by buttonInteraction.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (isButtonPressed) 0.94f else 1.0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "pkceButtonScale",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        // Organische Material-Shapes im Hintergrund
        Box(
            modifier = Modifier
                .size(340.dp)
                .offset(x = (-90).dp, y = (-60).dp)
                .rotate(primaryRotation)
                .scale(pulseScale)
                .alpha(0.24f)
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ),
                ),
        )

        Box(
            modifier = Modifier
                .size(290.dp)
                .align(Alignment.TopEnd)
                .offset(x = 95.dp, y = 90.dp)
                .rotate(secondaryRotation)
                .scale(2f - pulseScale)
                .alpha(0.20f)
                .clip(MaterialShapes.Clover8Leaf.toShape())
                .background(MaterialTheme.colorScheme.secondary),
        )

        Box(
            modifier = Modifier
                .size(320.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-80).dp, y = 110.dp)
                .rotate(secondaryRotation * 0.7f)
                .scale(pulseScale)
                .alpha(0.18f)
                .clip(MaterialShapes.SoftBurst.toShape())
                .background(MaterialTheme.colorScheme.tertiary),
        )

        Box(
            modifier = Modifier
                .size(220.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 60.dp, y = (-80).dp)
                .rotate(primaryRotation * 1.2f)
                .alpha(0.18f)
                .clip(MaterialShapes.Sunny.toShape())
                .background(MaterialTheme.colorScheme.primary),
        )

        // Vordergrund-Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(scrollState)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = LOGIN_CONTENT_MAX_WIDTH)
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    val activeCode = remember(selectedLanguage, strings.language) {
                        if (selectedLanguage == AppLanguage.SYSTEM) strings.language.code.uppercase()
                        else selectedLanguage.shortCode
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                languageMenuExpanded = true
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = strings.languageCardTitle,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = activeCode,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = languageMenuExpanded,
                        onDismissRequest = { languageMenuExpanded = false },
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val isSelected = lang == selectedLanguage
                            val label = if (lang == AppLanguage.SYSTEM) {
                                "${strings.languageSystemOption} (${resolveAppLanguage(lang).nativeName})"
                            } else {
                                lang.nativeLabel
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                trailingIcon = if (isSelected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    languageMenuExpanded = false
                                    onSelectLanguage(lang)
                                },
                            )
                        }
                    }
                }

                FilledTonalIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onOpenDiagnostics()
                    },
                    shapes = IconButtonDefaults.shapes(
                        shape = RoundedCornerShape(16.dp),
                        pressedShape = RoundedCornerShape(10.dp),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.BugReport,
                        contentDescription = strings.loginDiagnosticsCd,
                    )
                }
            }

            if (hasSharedContent) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = strings.featureTexts.connectToOpenShared,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Expressives Logo-Emblem mit MaterialShape
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(96.dp)
                        .scale(pulseScale * 0.98f)
                        .clip(MaterialShapes.Cookie12Sided.toShape())
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(48.dp),
                    )
                }

                Spacer(Modifier.height(18.dp))

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = "MATERIAL 3 EXPRESSIVE",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Expressify",
                    style = MaterialTheme.typography.displayMediumEmphasized,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = strings.loginHeroSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(14.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FeatureBadge(icon = Icons.Filled.Lock, label = "OAuth 2.0 PKCE")
                    FeatureBadge(icon = Icons.Filled.Speed, label = "App Remote + Web API")
                }
            }

            // Eigene Spotify Client-ID Karte
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.loginClientIdTitle,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.loginClientIdSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = clientIdInput,
                        onValueChange = updateClientId,
                        label = { Text(strings.loginClientIdLabel) },
                        placeholder = { Text(strings.loginClientIdPlaceholder) },
                        singleLine = true,
                        // Ohne Autokorrektur und mit lateinischen Zeichen: Sonst verändern manche Tastaturen die ID
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = { if (isValidId) connect() else defaultKeyboardAction(ImeAction.Done) },
                        ),
                        isError = clientIdInput.isNotBlank() && !isValidId,
                        shape = RoundedCornerShape(18.dp),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val pasted = clipboard?.primaryClip?.getItemAt(0)
                                            ?.coerceToText(context)
                                            ?.toString()
                                            ?.trim()
                                            .orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                            updateClientId(pasted)
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = strings.loginPasteCd,
                                    )
                                }
                                if (clientIdInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            updateClientId("")
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = strings.loginClearCd,
                                        )
                                    }
                                }
                            }
                        },
                        supportingText = {
                            val (msg, color) = when {
                                clientIdInput.isBlank() ->
                                    strings.loginHintEmpty to MaterialTheme.colorScheme.onSurfaceVariant

                                isValidId ->
                                    strings.loginHintValid to MaterialTheme.colorScheme.primary

                                else ->
                                    strings.loginHintInvalid to MaterialTheme.colorScheme.error
                            }
                            Text(
                                text = msg,
                                color = color,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                guideExpanded = !guideExpanded
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = strings.loginGuideHeader,
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = strings.loginGuideSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (guideExpanded) strings.loginCollapseCd else strings.loginExpandCd,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    AnimatedVisibility(visible = guideExpanded) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Kurzer Beruhigungs-Hinweis
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(18.dp),
                                    )
                                    Text(
                                        text = strings.loginIntroWhy,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }

                            // Schritt 1
                            TutorialStepCard(
                                stepNumber = 1,
                                title = strings.loginStep1Title,
                                description = strings.loginStep1Desc,
                            ) {
                                FilledTonalButton(
                                    onClick = openDashboard,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.loginOpenDashboardBtn)
                                }
                            }

                            // Schritt 2
                            TutorialStepCard(
                                stepNumber = 2,
                                title = strings.loginStep2Title,
                                description = strings.loginStep2Desc,
                            )

                            // Schritt 3
                            TutorialStepCard(
                                stepNumber = 3,
                                title = strings.loginStep3Title,
                                description = strings.loginStep3Desc,
                            ) {
                                CopyValueRow(
                                    label = "Redirect URI",
                                    value = SpotifyConfig.REDIRECT_URI,
                                    isCopied = copiedFieldKey == "redirect",
                                    copyLabel = strings.loginCopyLabel,
                                    copiedLabel = strings.loginCopiedLabel,
                                    onCopy = { copyToClipboard("redirect", "Redirect URI", SpotifyConfig.REDIRECT_URI) },
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier
                                                .padding(top = 1.dp)
                                                .size(16.dp),
                                        )
                                        Text(
                                            text = strings.loginStep3Warn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }
                            }

                            // Schritt 4
                            TutorialStepCard(
                                stepNumber = 4,
                                title = strings.loginStep4Title,
                                description = strings.loginStep4Desc,
                            ) {
                                CopyValueRow(
                                    label = "Android Package Name",
                                    value = SpotifyConfig.PACKAGE_NAME,
                                    isCopied = copiedFieldKey == "package",
                                    copyLabel = strings.loginCopyLabel,
                                    copiedLabel = strings.loginCopiedLabel,
                                    onCopy = { copyToClipboard("package", "Package Name", SpotifyConfig.PACKAGE_NAME) },
                                )
                                CopyValueRow(
                                    label = "SHA-1 Fingerprint",
                                    value = runtimeSha1,
                                    isCopied = copiedFieldKey == "sha1",
                                    copyLabel = strings.loginCopyLabel,
                                    copiedLabel = strings.loginCopiedLabel,
                                    onCopy = { copyToClipboard("sha1", "SHA-1 Fingerprint", runtimeSha1) },
                                )
                            }

                            // Schritt 5
                            TutorialStepCard(
                                stepNumber = 5,
                                title = strings.loginStep5Title,
                                description = strings.loginStep5Desc,
                            )

                            // Schritt 6
                            TutorialStepCard(
                                stepNumber = 6,
                                title = strings.loginStep6Title,
                                description = strings.loginStep6Desc,
                            )

                            // Kompakter Hilfe-Block
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = strings.loginFaqTitle,
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Text(
                                        text = strings.loginFaqRedirect,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = strings.loginFaqHex,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (error != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                    ) {
                        Text(
                            text = strings.support.authError(error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }

                Button(
                    onClick = connect,
                    enabled = isValidId,
                    interactionSource = buttonInteraction,
                    shapes = ButtonDefaults.shapes(
                        shape = RoundedCornerShape(28.dp),
                        pressedShape = RoundedCornerShape(16.dp),
                    ),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .scale(buttonScale),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Login,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = strings.loginConnectBtn,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = strings.loginPkceFooter,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TutorialStepCard(
    stepNumber: Int,
    title: String,
    description: String,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50),
                    // Der Kreis wächst mit der Schriftgröße, sonst wird die Zahl angeschnitten
                    modifier = Modifier.size(26.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stepNumber.toString(),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            content()
        }
    }
}

@Composable
private fun CopyValueRow(
    label: String,
    value: String,
    isCopied: Boolean,
    copyLabel: String,
    copiedLabel: String,
    onCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onCopy),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            FilledTonalButton(
                onClick = onCopy,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Icon(
                    imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = label,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isCopied) copiedLabel else copyLabel,
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun FeatureBadge(
    icon: ImageVector,
    label: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
