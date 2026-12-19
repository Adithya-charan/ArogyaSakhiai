package com.hc05.companion.ui.screens

import com.hc05.companion.core.ai.runtime.H5AssistantGateway
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.NotInterested
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.ai.ProtocolCitation
import com.hc05.companion.core.ai.nativeengine.InstallPhase
import com.hc05.companion.core.ai.nativeengine.LocalModelCatalog
import com.hc05.companion.core.ai.nativeengine.ModelInstallState
import com.hc05.companion.core.ai.runtime.OllamaConfig
import com.hc05.companion.core.designsystem.BadgeTone
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcHairlineDivider
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcModalBottomSheet
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.HcPanel
import com.hc05.companion.core.designsystem.HcRadius
import com.hc05.companion.core.designsystem.HcResponsiveContainer
import com.hc05.companion.core.designsystem.HcStatusBadge
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.hcPressScale
import com.hc05.companion.core.designsystem.hcRipple
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.ui.common.StaticProtocolCatalog
import com.hc05.companion.ui.viewmodel.AssistantChatEntry
import com.hc05.companion.ui.viewmodel.AssistantUiState
import kotlinx.coroutines.launch

@Composable
fun AssistantScreen(
    uiState: AssistantUiState,
    onDraftChange: (String) -> Unit,
    onSubmitQuery: (query: String, forcedProtocolId: String?) -> Unit,
    onCancelGeneration: () -> Unit = {},
    onRetryConnection: () -> Unit = {},
    onUpdateDebugConfig: (enabled: Boolean, baseUrl: String, modelId: String) -> Unit = { _, _, _ -> },
    onImportModelUri: (Uri) -> Unit = {},
    onRemoveInstalledModel: () -> Unit = {},
    onClearMessages: () -> Unit,
    onOpenProtocolLibrary: (protocolId: String?) -> Unit,
    onOpenEmergencyReferralWorkflow: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    val voiceHintText = hcString(LocR.string.assistant_voice_prepared)
    var showDebugConfigSheet by remember { mutableStateOf(false) }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportModelUri(uri)
        }
    }

    val composerInteraction = remember { MutableInteractionSource() }
    val isComposerFocused by composerInteraction.collectIsFocusedAsState()
    val composerBorderColor by animateColorAsState(
        targetValue = if (isComposerFocused) HcColors.Primary else HcColors.Border,
        animationSpec = HcMotion.selectionSpec(reducedMotion),
        label = "assistant_composer_border"
    )
    val micInteraction = remember { MutableInteractionSource() }

    val showPendingIndicator = uiState.isProcessing && uiState.messages.none { it.isStreaming }

    LaunchedEffect(uiState.messages.size, showPendingIndicator) {
        val totalItems = uiState.messages.size + if (showPendingIndicator) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    HcResponsiveContainer(
        modifier = Modifier
            .fillMaxSize()
            .background(HcColors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Minimal WhatsApp-style Forest Green Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(HcColors.ForestGreen)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = HcIcons.AssistantNode,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (uiState.isDebugProviderConfigurable) {
                                    Modifier
                                        .clip(RoundedCornerShape(HcRadius.xs))
                                        .clickable(role = Role.Button) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showDebugConfigSheet = true
                                        }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Text(
                            text = hcString(LocR.string.assistant_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitleText = when {
                            uiState.isProcessing -> hcString(LocR.string.assistant_generating)
                            uiState.isStandaloneNativeReady -> hcString(
                                LocR.string.assistant_subtitle_native_ready,
                                uiState.engineStatus.modelIdentifier ?: LocalModelCatalog.GEMMA_3_1B_IT_INT4.fileName
                            )
                            uiState.engineStatus.modelAvailability == ModelAvailability.READY -> hcString(
                                LocR.string.assistant_subtitle_dev_ready,
                                uiState.engineStatus.modelIdentifier ?: OllamaConfig.DEFAULT_MODEL_ID
                            )
                            uiState.engineStatus.modelAvailability == ModelAvailability.INITIALIZING ->
                                hcString(LocR.string.assistant_subtitle_connecting)
                            uiState.engineStatus.modelAvailability == ModelAvailability.ERROR ->
                                hcString(LocR.string.assistant_subtitle_dev_error)
                            uiState.engineStatus.modelIdentifier == H5AssistantGateway.BOOK_ID ->
                                hcString(LocR.string.assistant_subtitle_book)
                            else -> hcString(LocR.string.assistant_subtitle)
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (uiState.messages.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClearMessages()
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = hcString(LocR.string.assistant_clear),
                                color = Color.White
                            )
                        }
                    } else {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenProtocolLibrary(null)
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = hcString(LocR.string.action_protocols),
                                color = Color.White
                            )
                        }
                    }
                }

                // Conversational Stream
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (uiState.messages.isEmpty() && !uiState.isProcessing) {
                        item(key = "assistant_unavailable_empty") {
                            val isReady = uiState.engineStatus.modelAvailability == ModelAvailability.READY
                            val isError = uiState.engineStatus.modelAvailability == ModelAvailability.ERROR
                            val bookOnly = uiState.engineStatus.modelIdentifier == H5AssistantGateway.BOOK_ID && !isReady
                            val emptyTitle = when {
                                uiState.isStandaloneNativeReady -> hcString(LocR.string.assistant_native_empty_title)
                                bookOnly -> hcString(LocR.string.assistant_book_empty_title)
                                isReady -> hcString(LocR.string.assistant_dev_empty_title)
                                else -> hcString(LocR.string.assistant_engine_status)
                            }
                            val emptyDesc = when {
                                uiState.isStandaloneNativeReady -> hcString(
                                    LocR.string.assistant_native_empty_desc,
                                    uiState.engineStatus.modelIdentifier ?: LocalModelCatalog.GEMMA_3_1B_IT_INT4.fileName
                                )
                                bookOnly -> hcString(LocR.string.assistant_book_empty_desc)
                                isReady -> hcString(
                                    LocR.string.assistant_dev_empty_desc,
                                    uiState.engineStatus.modelIdentifier ?: OllamaConfig.DEFAULT_MODEL_ID
                                )
                                else -> hcString(LocR.string.assistant_engine_desc)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .background(HcColors.Surface, CircleShape)
                                        .border(1.dp, HcColors.PrimaryBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = HcIcons.AssistantNode,
                                        contentDescription = null,
                                        tint = HcColors.Primary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Text(
                                    text = emptyTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = HcColors.TextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = emptyDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = HcColors.TextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isError && uiState.isDebugProviderConfigurable) {
                                        OutlinedButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onRetryConnection()
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            border = BorderStroke(1.dp, HcColors.BorderStrong),
                                            shape = RoundedCornerShape(HcRadius.pill)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = null,
                                                tint = HcColors.TextPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = hcString(LocR.string.assistant_retry),
                                                color = HcColors.TextPrimary
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onOpenProtocolLibrary(null)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        border = BorderStroke(1.dp, HcColors.PrimaryBorder),
                                        shape = RoundedCornerShape(HcRadius.pill)
                                    ) {
                                        Icon(
                                            imageVector = HcIcons.ProtocolManual,
                                            contentDescription = null,
                                            tint = HcColors.Primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = hcString(LocR.string.assistant_open_protocols_btn),
                                            color = HcColors.Primary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                OfflineModelInstallCard(
                                    installState = uiState.modelInstallState,
                                    onPickModelFile = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        modelPickerLauncher.launch(arrayOf("*/*"))
                                    },
                                    onRemoveModel = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRemoveInstalledModel()
                                    }
                                )
                            }
                        }
                    } else {
                        items(
                            items = uiState.messages,
                            key = { it.id }
                        ) { entry ->
                            AssistantChatBubble(
                                entry = entry,
                                isDebugConfigurable = uiState.isDebugProviderConfigurable,
                                onCancelGeneration = onCancelGeneration,
                                onSelectClarificationOption = { option ->
                                    onSubmitQuery(option, null)
                                },
                                onRetryConnection = onRetryConnection,
                                onOpenProtocolLibrary = onOpenProtocolLibrary,
                                onOpenEmergencyReferralWorkflow = onOpenEmergencyReferralWorkflow
                            )
                        }
                        if (showPendingIndicator) {
                            item(key = "assistant_generating_indicator") {
                                GeneratingIndicatorBubble(onCancel = onCancelGeneration)
                            }
                        }
                    }
                }

                // Compact Quick Topic Chips
                val topics = listOf(
                    hcString(LocR.string.assistant_topic_anc) to "proto_anc",
                    hcString(LocR.string.assistant_topic_hbnc) to "proto_hbnc",
                    hcString(LocR.string.assistant_topic_imm) to "proto_imm",
                    hcString(LocR.string.assistant_topic_ors) to "proto_ors"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    topics.forEach { (label, protocolId) ->
                        val topicInteraction = remember(protocolId) { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .hcPressScale(topicInteraction, 0.96f)
                                .clip(RoundedCornerShape(HcRadius.pill))
                                .clickable(
                                    interactionSource = topicInteraction,
                                    indication = hcRipple(bounded = true),
                                    enabled = !uiState.isProcessing,
                                    role = Role.Button
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSubmitQuery(label, protocolId)
                                },
                            shape = RoundedCornerShape(HcRadius.pill),
                            color = HcColors.Surface,
                            border = BorderStroke(1.dp, HcColors.Border),
                            shadowElevation = 0.dp
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HcColors.TextPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Minimal WhatsApp-style Bottom Input Bar with smooth focus transition
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                        shape = RoundedCornerShape(HcRadius.pill),
                        color = HcColors.Surface,
                        border = BorderStroke(if (isComposerFocused) 1.5.dp else 1.dp, composerBorderColor),
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (uiState.inputDraft.isEmpty()) {
                                    Text(
                                        text = hcString(LocR.string.assistant_input_hint),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = HcColors.TextTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = uiState.inputDraft,
                                    onValueChange = onDraftChange,
                                    interactionSource = composerInteraction,
                                    maxLines = 3,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(
                                        onSend = {
                                            if (uiState.inputDraft.isNotBlank() && !uiState.isProcessing) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSubmitQuery(uiState.inputDraft, null)
                                            }
                                        }
                                    ),
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = HcColors.TextPrimary),
                                    cursorBrush = SolidColor(HcColors.Primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        snackbarHostState.showSnackbar(voiceHintText)
                                    }
                                },
                                interactionSource = micInteraction,
                                modifier = Modifier
                                    .size(44.dp)
                                    .hcPressScale(micInteraction, 0.9f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MicNone,
                                    contentDescription = voiceHintText,
                                    tint = HcColors.TextSecondary
                                )
                            }
                        }
                    }

                    // Circular Send / Stop Button with state-aware scale and color
                    val isProcessing = uiState.isProcessing
                    val canSend = uiState.inputDraft.isNotBlank() && !isProcessing
                    val actionEnabled = isProcessing || canSend
                    val sendBg by animateColorAsState(
                        targetValue = when {
                            isProcessing -> HcColors.UrgentContainer
                            canSend -> HcColors.ForestGreen
                            else -> HcColors.SurfaceMuted
                        },
                        animationSpec = HcMotion.selectionSpec(reducedMotion),
                        label = "send_bg"
                    )
                    val sendTint by animateColorAsState(
                        targetValue = when {
                            isProcessing -> HcColors.Urgent
                            canSend -> Color.White
                            else -> HcColors.TextTertiary
                        },
                        animationSpec = HcMotion.selectionSpec(reducedMotion),
                        label = "send_tint"
                    )
                    val readyScale by animateFloatAsState(
                        targetValue = if (actionEnabled || reducedMotion) 1f else 0.94f,
                        animationSpec = HcMotion.selectionSpec(reducedMotion),
                        label = "send_ready_scale"
                    )
                    val sendInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .graphicsLayer {
                                scaleX = readyScale
                                scaleY = readyScale
                            }
                            .hcPressScale(sendInteraction, 0.92f)
                            .clip(CircleShape)
                            .background(sendBg)
                            .clickable(
                                interactionSource = sendInteraction,
                                indication = hcRipple(
                                    bounded = true,
                                    color = if (isProcessing) HcColors.Urgent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.22f)
                                ),
                                enabled = actionEnabled,
                                role = Role.Button
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isProcessing) {
                                    onCancelGeneration()
                                } else {
                                    onSubmitQuery(uiState.inputDraft, null)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isProcessing) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,
                            contentDescription = if (isProcessing) {
                                hcString(LocR.string.assistant_stop)
                            } else {
                                hcString(LocR.string.assistant_send)
                            },
                            tint = sendTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp)
            )

            if (showDebugConfigSheet && uiState.isDebugProviderConfigurable && uiState.debugConfig != null) {
                DebugOllamaConfigSheet(
                    config = uiState.debugConfig,
                    onDismiss = { showDebugConfigSheet = false },
                    onSaveAndTest = { enabled, baseUrl, modelId ->
                        onUpdateDebugConfig(enabled, baseUrl, modelId)
                        showDebugConfigSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun OfflineModelInstallCard(
    installState: ModelInstallState,
    onPickModelFile: () -> Unit,
    onRemoveModel: () -> Unit
) {
    HcPanel(
        modifier = Modifier.fillMaxWidth(),
        containerColor = HcColors.Surface,
        borderColor = HcColors.Border,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = hcString(LocR.string.model_install_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = HcColors.TextPrimary
                )
                if (installState is ModelInstallState.Installed) {
                    HcStatusBadge(
                        label = hcString(
                            LocR.string.model_installed_badge,
                            installState.sha256Hex.take(8)
                        ),
                        tone = BadgeTone.EMERALD
                    )
                }
            }

            when (installState) {
                ModelInstallState.NotInstalled -> {
                    Text(
                        text = hcString(
                            LocR.string.model_install_not_installed,
                            LocalModelCatalog.GEMMA_3_1B_IT_INT4.displayName
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.TextSecondary
                    )
                    OutlinedButton(
                        onClick = onPickModelFile,
                        modifier = Modifier.heightIn(min = 44.dp),
                        border = BorderStroke(1.dp, HcColors.PrimaryBorder),
                        shape = RoundedCornerShape(HcRadius.pill)
                    ) {
                        Text(
                            text = hcString(LocR.string.model_install_btn),
                            color = HcColors.Primary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                ModelInstallState.Checking -> {
                    Text(
                        text = hcString(LocR.string.model_phase_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.TextSecondary
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(HcRadius.pill)),
                        color = HcColors.Primary,
                        trackColor = HcColors.SurfaceMuted
                    )
                }

                is ModelInstallState.Installing -> {
                    val phaseText = when (installState.phase) {
                        InstallPhase.CHECKING_STORAGE -> hcString(LocR.string.model_phase_checking)
                        InstallPhase.COPYING_AND_HASHING -> hcString(
                            LocR.string.model_phase_copying,
                            (installState.progress * 100).toInt().coerceIn(0, 100)
                        )
                        InstallPhase.VERIFYING_RUNTIME -> hcString(LocR.string.model_phase_verifying)
                    }
                    Text(
                        text = phaseText,
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.TextSecondary
                    )
                    LinearProgressIndicator(
                        progress = { installState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(HcRadius.pill)),
                        color = HcColors.Primary,
                        trackColor = HcColors.SurfaceMuted
                    )
                }

                is ModelInstallState.Installed -> {
                    Text(
                        text = "${installState.modelName} · ${installState.filePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onRemoveModel,
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Text(
                                text = hcString(LocR.string.model_remove_btn),
                                style = MaterialTheme.typography.labelMedium,
                                color = HcColors.Urgent
                            )
                        }
                    }
                }

                is ModelInstallState.Failed -> {
                    Text(
                        text = installState.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = HcColors.Urgent
                    )
                    OutlinedButton(
                        onClick = onPickModelFile,
                        modifier = Modifier.heightIn(min = 44.dp),
                        border = BorderStroke(1.dp, HcColors.UrgentBorder),
                        shape = RoundedCornerShape(HcRadius.pill)
                    ) {
                        Text(
                            text = hcString(LocR.string.model_install_btn),
                            color = HcColors.Urgent,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneratingIndicatorBubble(onCancel: () -> Unit) {
    val reducedMotion = LocalHcReducedMotion.current
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            color = HcColors.Surface,
            border = BorderStroke(1.dp, HcColors.Border),
            shadowElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!reducedMotion) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = HcColors.Primary
                    )
                }
                Text(
                    text = hcString(LocR.string.assistant_generating),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HcColors.TextSecondary
                )
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCancel()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 32.dp)
                ) {
                    Text(
                        text = hcString(LocR.string.assistant_stop),
                        style = MaterialTheme.typography.labelMedium,
                        color = HcColors.Urgent
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DebugOllamaConfigSheet(
    config: OllamaConfig,
    onDismiss: () -> Unit,
    onSaveAndTest: (enabled: Boolean, baseUrl: String, modelId: String) -> Unit
) {
    var enabled by remember(config) { mutableStateOf(config.enabled) }
    var baseUrl by remember(config) { mutableStateOf(config.baseUrl) }
    var modelId by remember(config) { mutableStateOf(config.modelId) }
    val urlValid = remember(baseUrl) { OllamaConfig.isAllowedLocalOllamaUrl(baseUrl) }
    val invalidUrlMsg = hcString(LocR.string.assistant_dev_invalid_url)

    HcModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = hcString(LocR.string.assistant_dev_config_title),
                style = MaterialTheme.typography.titleLarge,
                color = HcColors.TextPrimary
            )
            Text(
                text = hcString(LocR.string.assistant_dev_config_desc),
                style = MaterialTheme.typography.bodySmall,
                color = HcColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = hcString(LocR.string.assistant_dev_enable_label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = HcColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it }
                )
            }
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text(hcString(LocR.string.assistant_dev_endpoint_label)) },
                singleLine = true,
                isError = enabled && !urlValid,
                supportingText = if (enabled && !urlValid) {
                    { Text(invalidUrlMsg, color = HcColors.Urgent) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = modelId,
                onValueChange = { modelId = it },
                label = { Text(hcString(LocR.string.assistant_dev_model_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text(hcString(LocR.string.action_cancel), color = HcColors.TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSaveAndTest(enabled, baseUrl, modelId) },
                    enabled = !enabled || (urlValid && modelId.isNotBlank()),
                    colors = ButtonDefaults.buttonColors(containerColor = HcColors.ForestGreen),
                    shape = RoundedCornerShape(HcRadius.pill)
                ) {
                    Text(hcString(LocR.string.assistant_dev_test_btn), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AssistantChatBubble(
    entry: AssistantChatEntry,
    isDebugConfigurable: Boolean,
    onCancelGeneration: () -> Unit,
    onSelectClarificationOption: (String) -> Unit,
    onRetryConnection: () -> Unit,
    onOpenProtocolLibrary: (String?) -> Unit,
    onOpenEmergencyReferralWorkflow: () -> Unit
) {
    val reducedMotion = LocalHcReducedMotion.current
    val haptic = LocalHapticFeedback.current

    if (entry.isFromUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .background(HcColors.ForestGreen, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = entry.userText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = entry.timestampLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }
        return
    }

    if (entry.isCancelledNotice) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            Surface(
                shape = RoundedCornerShape(HcRadius.pill),
                color = HcColors.SurfaceSubtle,
                border = BorderStroke(1.dp, HcColors.Border),
                shadowElevation = 0.dp
            ) {
                Text(
                    text = hcString(LocR.string.assistant_cancelled),
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        return
    }

    val response = entry.response ?: return
    val context = LocalContext.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        when (val target = response) {
                is AssistantResponse.ProtocolAnswer -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        color = HcColors.Surface,
                        border = BorderStroke(1.dp, HcColors.Border),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = target.answerText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = HcColors.TextPrimary
                            )
                            if (entry.isStreaming) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = hcString(LocR.string.assistant_generating),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HcColors.TextTertiary
                                    )
                                    TextButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onCancelGeneration()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.heightIn(min = 28.dp)
                                    ) {
                                        Text(
                                            text = hcString(LocR.string.assistant_stop),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = HcColors.Urgent
                                        )
                                    }
                                }
                            }
                            if (!target.clinicalNotice.isNullOrBlank()) {
                                Text(
                                    text = target.clinicalNotice!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HcColors.TextSecondary
                                )
                            }
                            if (target.citations.isNotEmpty()) {
                                CitationsListBlock(
                                    citations = target.citations,
                                    onOpenProtocol = onOpenProtocolLibrary
                                )
                            }
                        }
                    }
                }

                is AssistantResponse.EmergencyReferral -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.9f),
                        shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
                        color = HcColors.UrgentContainer,
                        border = BorderStroke(1.dp, HcColors.UrgentBorder),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = HcIcons.EmergencyAlert,
                                    contentDescription = null,
                                    tint = HcColors.Urgent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = hcString(LocR.string.ai_emergency_header),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HcColors.Urgent
                                )
                            }
                            Text(
                                text = target.headline,
                                style = MaterialTheme.typography.titleSmall,
                                color = HcColors.TextPrimary
                            )
                            Text(
                                text = target.immediateInstruction,
                                style = MaterialTheme.typography.bodyMedium,
                                color = HcColors.TextPrimary
                            )
                            if (target.citations.isNotEmpty()) {
                                CitationsListBlock(
                                    citations = target.citations,
                                    onOpenProtocol = onOpenProtocolLibrary
                                )
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val noDialer = hcString(LocR.string.sk_em_no_dialer)
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:108"))) }
                                            .onFailure { android.widget.Toast.makeText(context, noDialer, android.widget.Toast.LENGTH_LONG).show() }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = HcColors.Urgent),
                                    shape = RoundedCornerShape(HcRadius.pill),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(hcString(LocR.string.referral_call_108), color = Color.White)
                                }
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenEmergencyReferralWorkflow()
                                    },
                                    border = BorderStroke(1.dp, HcColors.Urgent),
                                    shape = RoundedCornerShape(HcRadius.pill),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Text(hcString(LocR.string.assistant_log_referral), color = HcColors.Urgent)
                                }
                                if (!target.suggestedProtocolId.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onOpenProtocolLibrary(target.suggestedProtocolId)
                                        },
                                        border = BorderStroke(1.dp, HcColors.UrgentBorder),
                                        shape = RoundedCornerShape(HcRadius.pill),
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Text(hcString(LocR.string.action_protocols), color = HcColors.Urgent)
                                    }
                                }
                            }
                        }
                    }
                }

                is AssistantResponse.Clarification -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        color = HcColors.Surface,
                        border = BorderStroke(1.dp, HcColors.Border),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                    contentDescription = null,
                                    tint = HcColors.Warning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = hcString(LocR.string.ai_clarification_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HcColors.Warning
                                )
                            }
                            Text(
                                text = target.question,
                                style = MaterialTheme.typography.bodyLarge,
                                color = HcColors.TextPrimary
                            )
                            if (target.options.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    target.options.forEach { option ->
                                        OutlinedButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSelectClarificationOption(option)
                                            },
                                            border = BorderStroke(1.dp, HcColors.BorderStrong),
                                            shape = RoundedCornerShape(HcRadius.pill),
                                            modifier = Modifier.heightIn(min = 44.dp)
                                        ) {
                                            Text(option, color = HcColors.TextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is AssistantResponse.OutOfScopeRefusal -> {
                    val matchedProtocolId = target.suggestedProtocolId?.takeIf { it.isNotBlank() }
                    val matchedEntry = StaticProtocolCatalog.entries.firstOrNull { it.id == matchedProtocolId }
                    val matchedTitle = matchedEntry?.let { hcString(it.titleRes) }

                    Surface(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        color = HcColors.Surface,
                        border = BorderStroke(1.dp, HcColors.Border),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotInterested,
                                    contentDescription = null,
                                    tint = HcColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = hcString(LocR.string.ai_refusal_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HcColors.TextSecondary
                                )
                            }
                            Text(
                                text = target.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = HcColors.TextPrimary
                            )
                            Text(
                                text = target.guidance,
                                style = MaterialTheme.typography.bodySmall,
                                color = HcColors.TextSecondary
                            )
                            if (matchedEntry != null || matchedProtocolId != null) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenProtocolLibrary(matchedEntry?.id ?: matchedProtocolId)
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                    border = BorderStroke(1.dp, HcColors.PrimaryBorder),
                                    shape = RoundedCornerShape(HcRadius.pill),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = HcIcons.ProtocolManual,
                                        contentDescription = null,
                                        tint = HcColors.Primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (matchedTitle != null) {
                                            hcString(LocR.string.assistant_open_matched_protocol, matchedTitle)
                                        } else {
                                            hcString(LocR.string.assistant_open_protocols_btn)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = HcColors.Primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                is AssistantResponse.EngineUnavailable -> {
                    val matchedEntry = StaticProtocolCatalog.entries.firstOrNull { it.id == target.suggestedProtocolId }
                    val matchedTitle = matchedEntry?.let { hcString(it.titleRes) }

                    Surface(
                        modifier = Modifier.fillMaxWidth(0.88f),
                        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
                        color = HcColors.Surface,
                        border = BorderStroke(1.dp, HcColors.Border),
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = when {
                                    !target.errorMessage.isNullOrBlank() -> target.errorMessage!!
                                    matchedTitle != null -> hcString(LocR.string.assistant_placeholder_reply, matchedTitle)
                                    else -> hcString(LocR.string.assistant_placeholder_reply_general)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = HcColors.TextPrimary
                            )
                            HcHairlineDivider()
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenProtocolLibrary(matchedEntry?.id)
                                    },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    border = BorderStroke(1.dp, HcColors.Primary),
                                    shape = RoundedCornerShape(HcRadius.pill),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = HcIcons.ProtocolManual,
                                        contentDescription = null,
                                        tint = HcColors.Primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (matchedTitle != null) {
                                            hcString(LocR.string.assistant_open_matched_protocol, matchedTitle)
                                        } else {
                                            hcString(LocR.string.assistant_open_protocols_btn)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = HcColors.Primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isDebugConfigurable) {
                                    TextButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onRetryConnection()
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Text(
                                            text = hcString(LocR.string.assistant_retry),
                                            color = HcColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }
}

@Composable
private fun CitationsListBlock(
    citations: List<ProtocolCitation>,
    onOpenProtocol: (String?) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalHcReducedMotion.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        citations.forEach { citation ->
            var expanded by remember(citation.protocolId, citation.sectionTitle) { mutableStateOf(false) }
            val chevronRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = HcMotion.selectionSpec(reducedMotion),
                label = "citation_chevron"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(HcMotion.componentSpec(reducedMotion))
                    .clip(RoundedCornerShape(HcRadius.sm))
                    .background(HcColors.SurfaceSubtle)
                    .border(1.dp, HcColors.Border, RoundedCornerShape(HcRadius.sm))
                    .clickable(
                        indication = hcRipple(bounded = true),
                        interactionSource = remember { MutableInteractionSource() },
                        role = Role.Button
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = !expanded
                    }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val pageSuffix = citation.pageReference?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                    Text(
                        text = "${citation.protocolCode} · ${citation.sectionTitle}$pageSuffix",
                        style = MaterialTheme.typography.labelMedium,
                        color = HcColors.Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = HcColors.Primary,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }
                Text(
                    text = citation.excerpt,
                    style = MaterialTheme.typography.bodySmall,
                    color = HcColors.TextSecondary,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(HcMotion.componentSpec(reducedMotion)) +
                        fadeIn(HcMotion.selectionSpec(reducedMotion)),
                    exit = shrinkVertically(HcMotion.selectionSpec(reducedMotion)) +
                        fadeOut(HcMotion.tapSpec(reducedMotion))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenProtocol(citation.protocolId)
                            },
                            modifier = Modifier.heightIn(min = 36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = hcString(LocR.string.action_open),
                                style = MaterialTheme.typography.labelMedium,
                                color = HcColors.Primary
                            )
                        }
                    }
                }
            }
        }
    }
}
