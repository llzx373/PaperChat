package com.paperchat.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.paperchat.BuildConfig
import com.paperchat.data.SearchMode
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.search.SearchKind
import com.paperchat.ui.component.PaperChoiceChip
import com.paperchat.ui.component.PaperFieldLabel
import com.paperchat.ui.component.PaperSectionTitle
import com.paperchat.ui.component.PaperSwitch
import com.paperchat.ui.component.PaperTextField
import com.paperchat.ui.component.ThinkingDots
import com.paperchat.ui.theme.PaperTheme

@Composable
fun SearchProvidersPage(
    initial: ChatSettings,
    testState: SearchTestState,
    onBack: () -> Unit,
    onSave: (ChatSettings) -> Unit,
    onTest: (ChatSettings) -> Unit,
    /** 高德隐私选择由 ChatViewModel 持久化并同步 SDK，不触发本页的“保存并返回”。 */
    onMapPrivacyDecision: (Boolean) -> Unit = {},
) {
    val colors = PaperTheme.colors
    var draft by remember(initial) { mutableStateOf(initial) }
    var revealDeepSeekKey by remember { mutableStateOf(false) }
    var revealBochaKey by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showMapPicker by remember { mutableStateOf(false) }
    var showMapPrivacy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        PaperTopBar(
            start = {
                PaperIcon(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            center = {
                Text(
                    text = "搜索服务",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            },
            end = {
                PaperTextButton(
                    text = "保存",
                    onClick = {
                        val deepSeekError = draft.deepSeekSearchBaseUrl
                            .takeIf { it.isNotBlank() }
                            ?.let {
                                NetworkSecurity.validateEndpoint(it, allowCleartext = false)
                            }
                        val bochaError = NetworkSecurity.validateEndpoint(
                            draft.bochaBaseUrl.ifBlank { SettingsStore.DEFAULT_BOCHA_BASE_URL },
                            allowCleartext = false,
                        )
                        validationError = deepSeekError ?: bochaError
                        if (validationError == null) onSave(draft)
                    },
                    color = colors.accent,
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 30.dp),
        ) {
            PaperSectionTitle("搜索提供商")
            validationError?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            Text(
                text = "只支持内置的 DeepSeek 与 Bocha。端点或 Key 留空时，使用对应的默认配置；不能新增或删除搜索提供商。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            Spacer(Modifier.height(22.dp))
            SearchProviderSection(
                kind = SearchKind.DEEPSEEK,
                title = "DeepSeek 搜索",
                subtitle = "默认复用 DeepSeek 对话供应商的端点与 Key",
                enabled = draft.deepSeekSearchEnabled,
                onEnabledChange = { enabled ->
                    var next = draft.copy(deepSeekSearchEnabled = enabled)
                    if (!enabled && next.searchKind == SearchKind.DEEPSEEK) {
                        val fallback = next.resolveSearchProvider()
                        next = next.copy(
                            searchProvider = (fallback ?: SearchKind.DEEPSEEK).id,
                            defaultSearchMode = if (fallback == null) {
                                SearchMode.OFF
                            } else {
                                next.defaultSearchMode
                            },
                        )
                    }
                    draft = next
                },
                endpoint = draft.deepSeekSearchBaseUrl,
                onEndpointChange = { draft = draft.copy(deepSeekSearchBaseUrl = it) },
                endpointPlaceholder = "留空则跟随 DeepSeek 对话供应商",
                apiKey = draft.deepSeekSearchKey,
                onApiKeyChange = { draft = draft.copy(deepSeekSearchKey = it) },
                keyPlaceholder = "留空则复用 DeepSeek 对话 Key",
                revealKey = revealDeepSeekKey,
                onToggleReveal = { revealDeepSeekKey = !revealDeepSeekKey },
                onTest = {
                    onTest(draft.copy(searchProvider = SearchKind.DEEPSEEK.id))
                },
                testState = testState,
            )

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
            Spacer(Modifier.height(22.dp))

            SearchProviderSection(
                kind = SearchKind.BOCHA,
                title = "Bocha 搜索",
                subtitle = "独立 Key；可设置时间范围",
                enabled = draft.bochaSearchEnabled,
                onEnabledChange = { enabled ->
                    var next = draft.copy(bochaSearchEnabled = enabled)
                    if (!enabled && next.searchKind == SearchKind.BOCHA) {
                        val fallback = next.resolveSearchProvider()
                        next = next.copy(
                            searchProvider = (fallback ?: SearchKind.BOCHA).id,
                            defaultSearchMode = if (fallback == null) {
                                SearchMode.OFF
                            } else {
                                next.defaultSearchMode
                            },
                        )
                    }
                    draft = next
                },
                endpoint = draft.bochaBaseUrl,
                onEndpointChange = { draft = draft.copy(bochaBaseUrl = it) },
                endpointPlaceholder = SettingsStore.DEFAULT_BOCHA_BASE_URL,
                apiKey = draft.bochaApiKey,
                onApiKeyChange = { draft = draft.copy(bochaApiKey = it) },
                keyPlaceholder = "BOCHA_API_KEY",
                revealKey = revealBochaKey,
                onToggleReveal = { revealBochaKey = !revealBochaKey },
                onTest = {
                    onTest(draft.copy(searchProvider = SearchKind.BOCHA.id))
                },
                testState = testState,
            )

            Spacer(Modifier.height(12.dp))
            PaperFieldLabel("Bocha 时间范围")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "noLimit" to "不限",
                    "oneDay" to "一天",
                    "oneWeek" to "一周",
                    "oneMonth" to "一月",
                    "oneYear" to "一年",
                ).forEach { (value, label) ->
                    PaperChoiceChip(
                        label = label,
                        selected = draft.bochaFreshness == value,
                        onClick = { draft = draft.copy(bochaFreshness = value) },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = colors.rule.copy(alpha = 0.8f))
            Spacer(Modifier.height(22.dp))

            if (draft.resolveSearchProvider() == null) {
                Text(
                    text = "当前没有启用的搜索提供商，搜索开关将无法开启。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                )
                Spacer(Modifier.height(18.dp))
            }

            PaperSectionTitle("通用")

            PaperFieldLabel("默认搜索提供商")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = when {
                        !draft.deepSeekSearchEnabled -> "DeepSeek · 已禁用"
                        !draft.isSearchProviderAvailable(SearchKind.DEEPSEEK) -> "DeepSeek · 未配置"
                        else -> "DeepSeek"
                    },
                    selected = draft.searchKind == SearchKind.DEEPSEEK,
                    enabled = draft.isSearchProviderAvailable(SearchKind.DEEPSEEK),
                    onClick = { draft = draft.copy(searchProvider = SearchKind.DEEPSEEK.id) },
                )
                PaperChoiceChip(
                    label = when {
                        !draft.bochaSearchEnabled -> "Bocha · 已禁用"
                        draft.bochaApiKey.isBlank() -> "Bocha · 未配置"
                        else -> "Bocha"
                    },
                    selected = draft.searchKind == SearchKind.BOCHA,
                    enabled = draft.bochaSearchEnabled && draft.bochaApiKey.isNotBlank(),
                    onClick = { draft = draft.copy(searchProvider = SearchKind.BOCHA.id) },
                )
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("返回条目数")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(3, 5, 8, 10).forEach { count ->
                    PaperChoiceChip(
                        label = "$count 条",
                        selected = draft.searchCount == count,
                        onClick = { draft = draft.copy(searchCount = count) },
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            PaperFieldLabel("搜索超时")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(5_000, 8_000, 12_000, 20_000).forEach { timeout ->
                    PaperChoiceChip(
                        label = "${timeout / 1000}s",
                        selected = draft.searchTimeoutMs == timeout,
                        onClick = { draft = draft.copy(searchTimeoutMs = timeout) },
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "读取网页正文",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = "对 DeepSeek 搜索结果的前 3 条抓取正文；关闭可降低费用与延迟",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(top = 3.dp, end = 12.dp),
                    )
                }
                PaperSwitch(
                    checked = draft.fetchContent,
                    onCheckedChange = { draft = draft.copy(fetchContent = it) },
                    contentDescription = "读取网页正文",
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "测试搜索会发送一条固定查询并展示结果数量；不会触发正文抓取。搜索会把你的问题发送给所选服务商。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            Spacer(Modifier.height(38.dp))
            PaperSectionTitle("默认搜索行为")

            PaperFieldLabel("新会话默认搜索")
            Spacer(Modifier.height(9.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperChoiceChip(
                    label = "搜索开",
                    selected = SearchMode.isOn(draft.defaultSearchMode),
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.AUTO) },
                )
                PaperChoiceChip(
                    label = "搜索关",
                    selected = draft.defaultSearchMode == SearchMode.OFF,
                    onClick = { draft = draft.copy(defaultSearchMode = SearchMode.OFF) },
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "搜索会把你的问题发送给所选服务商。DeepSeek 搜索与正文抓取按次计费，每次搜索默认最多 2 条查询、抓取前 3 篇正文。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
            )

            if (MapCapability.isEnabled) {
                Spacer(Modifier.height(38.dp))
                PaperSectionTitle("地理参照")

                PaperTextField(
                    value = draft.mapCity,
                    onValueChange = { draft = draft.copy(mapCity = it) },
                    placeholder = "城市名，例如 杭州",
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                NavigationRow(
                    title = "在地图上选点",
                    subtitle = if (draft.amapPrivacyAgreed) {
                        pickerSubtitle(draft.mapLatitude, draft.mapLongitude)
                    } else {
                        "需要先同意高德地图隐私政策"
                    },
                    onClick = {
                        if (draft.amapPrivacyAgreed) {
                            showMapPicker = true
                        } else {
                            showMapPrivacy = true
                        }
                    },
                )
                if (draft.mapLatitude != null && draft.mapLongitude != null) {
                    PaperTextButton(
                        text = "清除坐标",
                        onClick = { draft = draft.copy(mapLatitude = null, mapLongitude = null) },
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "只用于让「附近」「这边」有参照：周边检索会把所选坐标当作圆心。不会申请定位权限，也不会上报真实位置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }

    if (MapCapability.isEnabled && showMapPrivacy) {
        MapPrivacyDialog(
            onAgree = {
                onMapPrivacyDecision(true)
                draft = draft.copy(amapPrivacyDecided = true, amapPrivacyAgreed = true)
                showMapPrivacy = false
                showMapPicker = true
            },
            onDecline = {
                onMapPrivacyDecision(false)
                draft = draft.copy(amapPrivacyDecided = true, amapPrivacyAgreed = false)
                showMapPrivacy = false
            },
        )
    }

    if (MapCapability.isEnabled && showMapPicker) {
        MapPickerDialog(
            initialCity = draft.mapCity,
            initialLatitude = draft.mapLatitude,
            initialLongitude = draft.mapLongitude,
            apiKey = BuildConfig.AMAP_WEB_KEY,
            onConfirm = { city, latitude, longitude ->
                draft = draft.copy(
                    mapCity = city,
                    mapLatitude = latitude,
                    mapLongitude = longitude,
                )
                showMapPicker = false
            },
            onDismiss = { showMapPicker = false },
        )
    }
}

@Composable
private fun SearchProviderSection(
    kind: SearchKind,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    endpoint: String,
    onEndpointChange: (String) -> Unit,
    endpointPlaceholder: String,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    keyPlaceholder: String,
    revealKey: Boolean,
    onToggleReveal: () -> Unit,
    onTest: () -> Unit,
    testState: SearchTestState,
) {
    val colors = PaperTheme.colors
    val relevantTest = when (testState) {
        SearchTestState.Idle -> SearchTestState.Idle
        is SearchTestState.Testing -> if (testState.kind == kind) testState else SearchTestState.Idle
        is SearchTestState.Finished -> if (testState.kind == kind) testState else SearchTestState.Idle
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (enabled) title else "$title · 已禁用",
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.ink else colors.inkTertiary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(top = 3.dp, end = 12.dp),
            )
        }
        PaperSwitch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
            contentDescription = "启用 $title",
        )
    }

    Spacer(Modifier.height(16.dp))
    PaperFieldLabel("接入端点")
    Spacer(Modifier.height(7.dp))
    PaperTextField(
        value = endpoint,
        onValueChange = onEndpointChange,
        placeholder = endpointPlaceholder,
    )

    Spacer(Modifier.height(18.dp))
    PaperFieldLabel("API Key")
    Spacer(Modifier.height(7.dp))
    PaperTextField(
        value = apiKey,
        onValueChange = onApiKeyChange,
        placeholder = keyPlaceholder,
        visualTransformation = if (revealKey) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailing = {
            PaperIcon(
                icon = if (revealKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = if (revealKey) "隐藏密钥" else "显示密钥",
                onClick = onToggleReveal,
                tint = colors.inkTertiary,
            )
        },
    )

    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (relevantTest) {
            SearchTestState.Idle -> Unit
            is SearchTestState.Testing -> {
                ThinkingDots(Modifier.size(38.dp, 14.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "正在测试…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkTertiary,
                )
            }

            is SearchTestState.Finished -> {
                Text(
                    text = relevantTest.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (relevantTest.ok) colors.success else colors.danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        PaperTextButton(
            text = "测试搜索",
            onClick = onTest,
            color = colors.accent,
            style = MaterialTheme.typography.labelMedium,
            enabled = enabled,
        )
    }
}
