package com.gogodpi.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gogodpi.app.benchmark.CustomSynthesizedConfig
import com.gogodpi.app.benchmark.StrategyBenchmarkManager
import com.gogodpi.app.benchmark.StrategyTestResult
import com.gogodpi.app.model.DpiStrategy
import com.gogodpi.app.model.UserCustomStrategy
import com.gogodpi.app.ui.AppLayoutProfile
import com.gogodpi.app.ui.DialogGlassBackdrop
import com.gogodpi.app.ui.Glass
import com.gogodpi.app.ui.GlassBadge
import com.gogodpi.app.ui.GlassButton
import com.gogodpi.app.ui.GlassButtonStyle
import com.gogodpi.app.ui.GlassCard
import com.gogodpi.app.ui.GlassChip
import com.gogodpi.app.ui.GlassIconButton
import com.gogodpi.app.ui.GlassProgressBar
import com.gogodpi.app.ui.liquidGlass
import kotlinx.coroutines.launch

private val ObsidianFilters = listOf(
    "Все",
    "Универсальные",
    "YouTube",
    "Discord",
    "Провайдеры",
    "Маскировка",
    "Мои"
)

private data class StrategyInspectModel(
    val key: String,
    val title: String,
    val category: String,
    val description: String,
    val rawArgs: String,
    val isCurrent: Boolean,
    val isBest: Boolean,
    val builtIn: DpiStrategy? = null,
    val custom: UserCustomStrategy? = null,
    val result: StrategyTestResult? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrategyTab(
    benchmarkManager: StrategyBenchmarkManager,
    uiProfile: AppLayoutProfile,
    selectedStrategyName: String,
    userConfigs: List<UserCustomStrategy>,
    enabledTargetCount: Int,
    isTesting: Boolean,
    isSynthesizing: Boolean,
    testProgress: Float,
    currentStratName: String,
    testResults: Map<DpiStrategy, StrategyTestResult>,
    bestStrategy: DpiStrategy?,
    isTelegramOnlyRunning: Boolean = false,
    contentPadding: PaddingValues,
    entryFocusRequester: FocusRequester? = null,
    railFocusRequester: FocusRequester? = null,
    onApplyStrategy: (String, String) -> Unit,
    onOpenTargetDialog: () -> Unit,
    onCreateCustom: () -> Unit,
    onEditCustom: (UserCustomStrategy) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onSynthesizeSuccess: (CustomSynthesizedConfig) -> Unit,
    onTelegramOnlyBlocked: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val testingKey by benchmarkManager.testingStrategyKey.collectAsState()
    val customTestResults by benchmarkManager.customTestResults.collectAsState()

    var selectedFilter by rememberSaveable { mutableStateOf("Все") }
    var inspectedKey by rememberSaveable { mutableStateOf(selectedStrategyName) }
    var phoneSheetKey by remember { mutableStateOf<String?>(null) }

    val busy = isTesting || isSynthesizing
    val inspectorActionFocus = remember { FocusRequester() }

    val builtInStrategies = remember { DpiStrategy.entries.filter { it != DpiStrategy.CUSTOM } }

    val displayedItems: List<StrategyInspectModel> = remember(
        selectedFilter, builtInStrategies, userConfigs, selectedStrategyName, testResults, customTestResults, bestStrategy
    ) {
        if (selectedFilter == "Мои") {
            userConfigs.map { u ->
                StrategyInspectModel(
                    key = u.id,
                    title = u.name,
                    category = "Мои конфиги",
                    description = u.description.ifBlank { "Пользовательская стратегия DPI Core v2" },
                    rawArgs = u.rawArgs,
                    isCurrent = selectedStrategyName == u.name || selectedStrategyName == u.id,
                    isBest = false,
                    custom = u,
                    result = customTestResults[u.id]
                )
            }
        } else {
            val filtered = if (selectedFilter == "Все") builtInStrategies
            else builtInStrategies.filter { s ->
                s.category.contains(selectedFilter, ignoreCase = true) ||
                    s.title.contains(selectedFilter, ignoreCase = true) ||
                    s.description.contains(selectedFilter, ignoreCase = true)
            }
            filtered.map { s ->
                StrategyInspectModel(
                    key = s.name,
                    title = s.title,
                    category = s.category,
                    description = s.description,
                    rawArgs = s.rawArgs,
                    isCurrent = selectedStrategyName == s.name,
                    isBest = bestStrategy == s,
                    builtIn = s,
                    result = testResults[s]
                )
            }
        }
    }

    val activeInspect: StrategyInspectModel? = remember(displayedItems, inspectedKey) {
        displayedItems.find { it.key == inspectedKey }
            ?: displayedItems.find { it.isCurrent }
            ?: displayedItems.firstOrNull()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1180.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Top Filter & Action Toolbar ─────────────────────────────────
            if (uiProfile.isExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ObsidianFilters.forEachIndexed { idx, filter ->
                            val chipLabel = when {
                                filter == "Мои" && userConfigs.isNotEmpty() -> "Мои · ${userConfigs.size}"
                                filter == "Маскировка" -> "Маски"
                                else -> filter
                            }
                            GlassChip(
                                label = chipLabel,
                                selected = selectedFilter == filter,
                                horizontalPadding = 10.dp,
                                fontSize = 12.sp,
                                onClick = { selectedFilter = filter },
                                modifier = if (idx == 0 && railFocusRequester != null) {
                                    Modifier.focusProperties { left = railFocusRequester }
                                } else Modifier
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassButton(
                            text = if (isTesting) "Стоп" else "Автотест",
                            icon = if (isTesting) Icons.Default.Stop else Icons.Default.PlayArrow,
                            accent = if (isTesting) Glass.Red else Glass.Green,
                            enabled = !isSynthesizing,
                            height = 38.dp,
                            onClick = {
                                if (busy) benchmarkManager.stopTesting()
                                else if (isTelegramOnlyRunning) onTelegramOnlyBlocked()
                                else coroutineScope.launch { benchmarkManager.runAutoTune() }
                            },
                            modifier = Modifier.width(116.dp)
                        )
                        GlassButton(
                            text = if (isSynthesizing) "Стоп" else "Синтез",
                            icon = if (isSynthesizing) Icons.Default.Stop else Icons.Default.AutoAwesome,
                            accent = if (isSynthesizing) Glass.Red else Glass.Label,
                            style = if (isSynthesizing) GlassButtonStyle.Prominent else GlassButtonStyle.Plain,
                            enabled = !isTesting,
                            height = 38.dp,
                            onClick = {
                                if (busy) benchmarkManager.stopTesting()
                                else if (isTelegramOnlyRunning) onTelegramOnlyBlocked()
                                else coroutineScope.launch {
                                    benchmarkManager.runCustomSynthesizer()?.let(onSynthesizeSuccess)
                                }
                            },
                            modifier = Modifier.width(106.dp)
                        )
                        GlassIconButton(
                            icon = Icons.Default.FilterList,
                            contentDescription = "Ресурсы для теста ($enabledTargetCount)",
                            onClick = onOpenTargetDialog,
                            size = 38.dp,
                            tint = Glass.Cyan
                        )
                    }
                }
            } else {
                // Compact Smartphone Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassButton(
                        text = if (isTesting) "Стоп" else "Автотест",
                        icon = if (isTesting) Icons.Default.Stop else Icons.Default.PlayArrow,
                        accent = if (isTesting) Glass.Red else Glass.Green,
                        enabled = !isSynthesizing,
                        height = 40.dp,
                        onClick = {
                            if (busy) benchmarkManager.stopTesting()
                            else if (isTelegramOnlyRunning) onTelegramOnlyBlocked()
                            else coroutineScope.launch { benchmarkManager.runAutoTune() }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassButton(
                        text = if (isSynthesizing) "Стоп" else "Синтез",
                        icon = if (isSynthesizing) Icons.Default.Stop else Icons.Default.AutoAwesome,
                        accent = if (isSynthesizing) Glass.Red else Glass.Label,
                        style = if (isSynthesizing) GlassButtonStyle.Prominent else GlassButtonStyle.Plain,
                        enabled = !isTesting,
                        height = 40.dp,
                        onClick = {
                            if (busy) benchmarkManager.stopTesting()
                            else if (isTelegramOnlyRunning) onTelegramOnlyBlocked()
                            else coroutineScope.launch {
                                benchmarkManager.runCustomSynthesizer()?.let(onSynthesizeSuccess)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassIconButton(
                        icon = Icons.Default.FilterList,
                        contentDescription = "Ресурсы",
                        onClick = onOpenTargetDialog,
                        size = 40.dp,
                        tint = Glass.Cyan
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ObsidianFilters.forEach { filter ->
                        val chipLabel = if (filter == "Мои" && userConfigs.isNotEmpty()) "Мои · ${userConfigs.size}" else filter
                        GlassChip(
                            label = chipLabel,
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter }
                        )
                    }
                }
            }

            // Live Benchmark Progress Bar
            AnimatedVisibility(
                visible = busy,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
            ) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = Glass.RowShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    GlassProgressBar(
                        progress = testProgress,
                        statusText = (if (isSynthesizing) "Синтез: " else "Проверка ($enabledTargetCount рес.): ") + currentStratName
                    )
                }
            }

            // ── Content Area: Master–Detail on TV/Tablet vs List + Sheet on Phone ──
            if (uiProfile.isExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // LEFT MASTER LIST (44% width, 1 clean focus stop per strategy!)
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 6.dp)
                    ) {
                        if (selectedFilter == "Мои") {
                            item(key = "create_custom") {
                                GlassButton(
                                    text = "Создать свою стратегию",
                                    icon = Icons.Default.Add,
                                    accent = Glass.Cyan,
                                    style = GlassButtonStyle.Plain,
                                    height = 44.dp,
                                    onClick = onCreateCustom,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester) else Modifier)
                                        .then(if (railFocusRequester != null) Modifier.focusProperties { left = railFocusRequester } else Modifier)
                                )
                            }
                        }

                        if (displayedItems.isEmpty()) {
                            item(key = "empty_master") {
                                EmptyStrategyState(
                                    title = if (selectedFilter == "Мои") "Своих стратегий нет" else "Нет стратегий",
                                    subtitle = if (selectedFilter == "Мои") "Создайте вручную или запустите «Синтез»" else "Выберите другой фильтр выше"
                                )
                            }
                        } else {
                            itemsIndexed(
                                items = displayedItems,
                                key = { _, item -> item.key }
                            ) { idx, item ->
                                val isInspected = activeInspect?.key == item.key
                                val itemMod = Modifier
                                    .fillMaxWidth()
                                    .then(if (idx == 0 && selectedFilter != "Мои" && entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester) else Modifier)
                                    .then(if (railFocusRequester != null) Modifier.focusProperties { left = railFocusRequester } else Modifier)
                                    .focusProperties { right = inspectorActionFocus }
                                    .onFocusChanged { st ->
                                        if (st.isFocused) inspectedKey = item.key
                                    }

                                MasterStrategyItem(
                                    item = item,
                                    isInspected = isInspected,
                                    isCardTesting = testingKey == item.key,
                                    onClick = {
                                        inspectedKey = item.key
                                        onApplyStrategy(item.custom?.name ?: item.key, item.rawArgs)
                                    },
                                    modifier = itemMod
                                )
                            }
                        }
                    }

                    // RIGHT DETAIL INSPECTOR (56% width, zero truncated descriptions!)
                    Box(
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                    ) {
                        if (activeInspect != null) {
                            StrategyInspectorPane(
                                item = activeInspect,
                                isCardTesting = testingKey == activeInspect.key,
                                testEnabled = !busy,
                                primaryActionFocus = inspectorActionFocus,
                                onApply = {
                                    onApplyStrategy(activeInspect.custom?.name ?: activeInspect.key, activeInspect.rawArgs)
                                },
                                onTest = {
                                    if (isTelegramOnlyRunning) {
                                        onTelegramOnlyBlocked()
                                    } else {
                                        val bi = activeInspect.builtIn
                                        val cu = activeInspect.custom
                                        if (bi != null) {
                                            coroutineScope.launch { benchmarkManager.testSingle(bi) }
                                        } else if (cu != null) {
                                            coroutineScope.launch { benchmarkManager.testCustomArgs(cu.id, cu.name, cu.rawArgs) }
                                        }
                                    }
                                },
                                onEdit = activeInspect.custom?.let { c -> { onEditCustom(c) } },
                                onDelete = activeInspect.custom?.let { c -> { onDeleteCustom(c.id) } },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            EmptyStrategyState(
                                title = "Выберите стратегию",
                                subtitle = "Наведите фокус на любой пресет слева, чтобы увидеть подробности и результаты теста"
                            )
                        }
                    }
                }
            } else {
                // PHONE: 1-Column List + Bottom Sheet Inspector on Tap
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    if (selectedFilter == "Мои") {
                        item(key = "create_custom_phone") {
                            GlassButton(
                                text = "Создать свою стратегию",
                                icon = Icons.Default.Add,
                                accent = Glass.Cyan,
                                style = GlassButtonStyle.Plain,
                                height = 42.dp,
                                onClick = onCreateCustom,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (displayedItems.isEmpty()) {
                        item(key = "empty_phone") {
                            EmptyStrategyState(
                                title = if (selectedFilter == "Мои") "Своих стратегий пока нет" else "Нет стратегий",
                                subtitle = if (selectedFilter == "Мои") "Нажмите «Синтез» или создайте вручную" else "Выберите другую категорию"
                            )
                        }
                    } else {
                        itemsIndexed(displayedItems, key = { _, item -> item.key }) { _, item ->
                            MasterStrategyItem(
                                item = item,
                                isInspected = item.isCurrent,
                                isCardTesting = testingKey == item.key,
                                onClick = { phoneSheetKey = item.key },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    // Smartphone Bottom-Sheet Strategy Inspector
    val sheetItem = phoneSheetKey?.let { key -> displayedItems.find { it.key == key } }
    if (sheetItem != null) {
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
        Dialog(
            onDismissRequest = { phoneSheetKey = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            DialogGlassBackdrop()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                StrategyInspectorPane(
                    item = sheetItem,
                    isCardTesting = testingKey == sheetItem.key,
                    testEnabled = !busy,
                    primaryActionFocus = null,
                    showClose = true,
                    fillHeight = false,
                    cardShape = Glass.DialogShape,
                    cardTint = Glass.DialogFill,
                    onClose = { phoneSheetKey = null },
                    onApply = {
                        onApplyStrategy(sheetItem.custom?.name ?: sheetItem.key, sheetItem.rawArgs)
                        phoneSheetKey = null
                    },
                    onTest = {
                        if (isTelegramOnlyRunning) {
                            onTelegramOnlyBlocked()
                        } else {
                            val bi = sheetItem.builtIn
                            val cu = sheetItem.custom
                            if (bi != null) {
                                coroutineScope.launch { benchmarkManager.testSingle(bi) }
                            } else if (cu != null) {
                                coroutineScope.launch { benchmarkManager.testCustomArgs(cu.id, cu.name, cu.rawArgs) }
                            }
                        }
                    },
                    onEdit = sheetItem.custom?.let { c ->
                        {
                            phoneSheetKey = null
                            onEditCustom(c)
                        }
                    },
                    onDelete = sheetItem.custom?.let { c ->
                        {
                            phoneSheetKey = null
                            onDeleteCustom(c.id)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight)
                )
            }
        }
    }
}

@Composable
private fun MasterStrategyItem(
    item: StrategyInspectModel,
    isInspected: Boolean,
    isCardTesting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = when {
        item.isCurrent -> Glass.Green.copy(alpha = 0.14f)
        isInspected -> Color.White.copy(alpha = 0.08f)
        else -> Color.Unspecified
    }
    GlassCard(
        modifier = modifier,
        onClick = onClick,
        shape = Glass.RowShape,
        tint = tint,
        focusColor = Color.White,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = Glass.Label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isCurrent) {
                        Text(
                            text = "● Активна",
                            color = Glass.Green,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (item.isBest) {
                        Text(
                            text = "★ Лучшая",
                            color = Glass.Yellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            text = item.category,
                            color = Glass.Secondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            if (isCardTesting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Glass.Cyan,
                    strokeWidth = 2.dp
                )
            } else if (item.result != null) {
                Column(horizontalAlignment = Alignment.End) {
                    val res = item.result
                    val col = when {
                        res.isFullyHealthy -> Glass.Green
                        res.isWorking -> Glass.Orange
                        else -> Glass.Red
                    }
                    Text(
                        text = "${res.workingCount}/${res.totalCount}",
                        color = col,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (res.isWorking && res.latencyMs in 1..8999) {
                        Text(
                            text = "${res.latencyMs} мс",
                            color = Glass.Secondary,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrategyInspectorPane(
    item: StrategyInspectModel,
    isCardTesting: Boolean,
    testEnabled: Boolean,
    primaryActionFocus: FocusRequester?,
    showClose: Boolean = false,
    fillHeight: Boolean = true,
    cardShape: Shape = Glass.CardShape,
    cardTint: Color = Color.Unspecified,
    onClose: () -> Unit = {},
    onApply: () -> Unit,
    onTest: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val techTags = remember(item.rawArgs) { extractHumanTechTags(item.rawArgs) }

    GlassCard(
        modifier = modifier,
        shape = cardShape,
        tint = cardTint,
        contentPadding = PaddingValues(if (fillHeight) 20.dp else 18.dp)
    ) {
        Column(
            modifier = if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            verticalArrangement = if (fillHeight) Arrangement.SpaceBetween else Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.category.uppercase(),
                            color = Glass.Cyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = item.title,
                            color = Glass.Label,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isCurrent) {
                            GlassBadge("Активна", Glass.Green)
                        } else if (item.isBest) {
                            GlassBadge("★ Лучшая", Glass.Yellow)
                        }
                        if (showClose) {
                            GlassIconButton(Icons.Default.Close, "Закрыть", onClose, size = 32.dp, tint = Glass.Secondary)
                        }
                    }
                }

                // Full untruncated human description
                Text(
                    text = item.description,
                    color = Glass.Secondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )

                // Human-readable technology tags
                if (techTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        techTags.forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Glass.Cyan.copy(alpha = 0.12f))
                                    .border(0.8.dp, Glass.Cyan.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tag, color = Glass.Cyan, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, style = Glass.CompactTextStyle)
                            }
                        }
                    }
                }

                // Probe results tiles (when benchmarked)
                val res = item.result
                if (res != null && res.probes.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val summaryProbes = listOf(
                            "YouTube" to res.probes.find { it.host.contains("youtube.com", true) },
                            "Превью" to res.probes.find { it.host.contains("ytimg", true) },
                            "Видео" to res.probes.find { it.host.contains("sn-", true) || it.name.contains("GGC", true) },
                            "Discord" to res.probes.find { it.host.contains("discord.com", true) },
                            "Telegram" to res.probes.find { it.host.contains("telegram", true) }
                        )
                        summaryProbes.forEach { (label, probe) ->
                            val ok = probe != null && (probe.isTlsOk || probe.isHttpOk)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Glass.SurfaceRecessed)
                                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                                    .padding(vertical = 7.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(label, color = Glass.Secondary, fontSize = 10.sp, maxLines = 1)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        probe == null -> "—"
                                        ok && probe.pingMs in 1..8999 -> "${probe.pingMs} мс"
                                        ok -> "OK"
                                        else -> "Сбой"
                                    },
                                    color = when {
                                        probe == null -> Glass.Tertiary
                                        ok -> Glass.Green
                                        else -> Glass.Red
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    // Compact raw args preview box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Glass.SurfaceRecessed)
                            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = item.rawArgs,
                            color = Glass.Tertiary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Action Buttons Footer
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Glass.Separator)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassButton(
                        text = if (item.isCurrent) "Активна" else "Применить",
                        icon = if (item.isCurrent) Icons.Default.Check else null,
                        accent = if (item.isCurrent) Glass.Green else Color.White,
                        style = if (item.isCurrent) GlassButtonStyle.Plain else GlassButtonStyle.Prominent,
                        height = 44.dp,
                        onClick = onApply,
                        modifier = Modifier
                            .weight(1.15f)
                            .then(if (primaryActionFocus != null) Modifier.focusRequester(primaryActionFocus) else Modifier)
                    )
                    GlassButton(
                        text = if (isCardTesting) "Тест…" else "Проверить",
                        icon = Icons.Default.Speed,
                        accent = Glass.Label,
                        style = GlassButtonStyle.Plain,
                        enabled = testEnabled && !isCardTesting,
                        height = 44.dp,
                        onClick = onTest,
                        modifier = Modifier.weight(1f)
                    )
                    if (onEdit != null) {
                        GlassIconButton(Icons.Default.Edit, "Изменить", onEdit, size = 44.dp, tint = Glass.Secondary)
                    }
                    if (onDelete != null) {
                        GlassIconButton(Icons.Default.Delete, "Удалить", onDelete, size = 44.dp, tint = Glass.Red)
                    }
                }
            }
        }
    }
}

private fun extractHumanTechTags(rawArgs: String): List<String> {
    val low = rawArgs.lowercase()
    val tags = mutableListOf<String>()
    if (low.contains("wssize=")) tags.add("Window Clamp")
    if (low.contains("mss=")) tags.add("TCP MSS")
    if (low.contains("oob=") || low.contains("-o")) tags.add("OOB Маркер")
    if (low.contains("disorder=") || low.contains("-d")) tags.add("Disorder")
    if (low.contains("tlsrec=") || low.contains("-r")) tags.add("TLS Каскад")
    if (low.contains("split=") || low.contains("-s")) tags.add("SNI Сплит")
    if (low.contains("udp=fake")) tags.add("UDP Discord")
    if (low.contains("quic=fake")) tags.add("QUIC Обход")
    if (low.contains("http=")) tags.add("HTTP Маска")
    if (low.contains("tlsver=")) tags.add("TLS 1.2 Заголовок")
    return tags.take(6)
}

@Composable
private fun EmptyStrategyState(title: String, subtitle: String) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = Glass.CardShape,
        contentPadding = PaddingValues(28.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Glass.Label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = Glass.Secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}
