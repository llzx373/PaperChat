package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.EnabledModel
import com.paperchat.data.MessageRole
import com.paperchat.data.ModelEntity
import org.junit.Test

class ModelSwitchRulesTest {

    // ---------- FR-R12-01 入口条件 ----------

    @Test
    fun messageEntryRequiresAssistantIdleAndTwoModels() {
        assertThat(
            ModelSwitchRules.shouldShowMessageAction(
                role = MessageRole.ASSISTANT,
                streaming = false,
                clarifyPhase = ClarifyPhase.IDLE,
                modelCount = 2,
            ),
        ).isTrue()

        // 只有 1 个可用模型：隐藏。
        assertThat(
            ModelSwitchRules.shouldShowMessageAction(
                role = MessageRole.ASSISTANT,
                streaming = false,
                clarifyPhase = ClarifyPhase.IDLE,
                modelCount = 1,
            ),
        ).isFalse()

        // 用户消息：不显示。
        assertThat(
            ModelSwitchRules.shouldShowMessageAction(
                role = MessageRole.USER,
                streaming = false,
                clarifyPhase = ClarifyPhase.IDLE,
                modelCount = 3,
            ),
        ).isFalse()

        // 流式生成中：不显示。
        assertThat(
            ModelSwitchRules.shouldShowMessageAction(
                role = MessageRole.ASSISTANT,
                streaming = true,
                clarifyPhase = ClarifyPhase.IDLE,
                modelCount = 3,
            ),
        ).isFalse()
    }

    @Test
    fun messageEntryHiddenWhileClarificationIsActive() {
        ClarifyPhase.entries
            .filter { it != ClarifyPhase.IDLE }
            .forEach { phase ->
                assertThat(
                    ModelSwitchRules.shouldShowMessageAction(
                        role = MessageRole.ASSISTANT,
                        streaming = false,
                        clarifyPhase = phase,
                        modelCount = 3,
                    ),
                ).isFalse()
            }
    }

    @Test
    fun messageEntryShownWhileModelListIsLoading() {
        assertThat(
            ModelSwitchRules.shouldShowMessageAction(
                role = MessageRole.ASSISTANT,
                streaming = false,
                clarifyPhase = ClarifyPhase.IDLE,
                modelCount = 0,
                modelsLoading = true,
            ),
        ).isTrue()
    }

    // ---------- FR-R12-01 / 04 错误可重试分类 ----------

    @Test
    fun retryableErrorsMatchDocumentedKinds() {
        val retryable = listOf(
            "当前无网络，请检查连接后重试",
            "连接超时，请检查地址、网络与防火墙",
            "无法解析主机地址，请检查 IP / 域名是否正确",
            "请求过于频繁，请稍后再试",
            "服务暂时不可用，请稍后重试",
            "请求失败（HTTP 503）",
            "模型不存在或不可用",
            "上下文过长，请新建会话或缩短问题",
            "没有收到回复，请重试",
        )
        retryable.forEach { message ->
            assertWithMessage("应可重试：$message")
                .that(ModelSwitchRules.isRetryableError(message))
                .isTrue()
        }
    }

    @Test
    fun nonRetryableErrorsHideTheEntry() {
        val notRetryable = listOf(
            "密钥无效或没有权限，请检查设置",
            "账户余额不足，请前往服务商充值",
            "当前模型不支持图片输入，请切换视觉模型",
            "单条消息最多 4 张图片",
            "请先在设置中添加并启用模型",
            "请先在设置中填写 API Key",
            "编辑消息时不能添加附件",
            "DeepSeek 搜索端点：只允许 HTTPS",
        )
        notRetryable.forEach { message ->
            assertWithMessage("不应可重试：$message")
                .that(ModelSwitchRules.isRetryableError(message))
                .isFalse()
        }
    }

    @Test
    fun errorKindsAreClassifiedExplicitly() {
        assertThat(ModelSwitchRules.classifyError("账户余额不足，请前往服务商充值"))
            .isEqualTo(ModelSwitchErrorKind.BALANCE)
        assertThat(ModelSwitchRules.classifyError("密钥无效或没有权限，请检查设置"))
            .isEqualTo(ModelSwitchErrorKind.AUTH)
        assertThat(ModelSwitchRules.classifyError("当前模型不支持图片输入，请切换视觉模型"))
            .isEqualTo(ModelSwitchErrorKind.ATTACHMENT)
        assertThat(ModelSwitchRules.classifyError("请先在设置中添加并启用模型"))
            .isEqualTo(ModelSwitchErrorKind.NO_MODEL)
        assertThat(ModelSwitchRules.classifyError("请求过于频繁，请稍后再试"))
            .isEqualTo(ModelSwitchErrorKind.RATE_LIMIT)
        assertThat(ModelSwitchRules.classifyError("连接超时，请检查地址、网络与防火墙"))
            .isEqualTo(ModelSwitchErrorKind.TIMEOUT)
        assertThat(ModelSwitchRules.classifyError("请求失败（HTTP 502）"))
            .isEqualTo(ModelSwitchErrorKind.SERVER)
        assertThat(ModelSwitchRules.classifyError(null))
            .isEqualTo(ModelSwitchErrorKind.UNKNOWN)
    }

    @Test
    fun errorBannerEntryNeedsRetryableErrorAndTwoModels() {
        assertThat(
            ModelSwitchRules.shouldShowErrorAction(
                message = "请求过于频繁，请稍后再试",
                modelCount = 2,
                clarifyBusy = false,
            ),
        ).isTrue()

        assertThat(
            ModelSwitchRules.shouldShowErrorAction(
                message = "请求过于频繁，请稍后再试",
                modelCount = 1,
                clarifyBusy = false,
            ),
        ).isFalse()

        assertThat(
            ModelSwitchRules.shouldShowErrorAction(
                message = "请求过于频繁，请稍后再试",
                modelCount = 3,
                clarifyBusy = true,
            ),
        ).isFalse()

        assertThat(
            ModelSwitchRules.shouldShowErrorAction(
                message = "密钥无效或没有权限，请检查设置",
                modelCount = 3,
                clarifyBusy = false,
            ),
        ).isFalse()

        assertThat(
            ModelSwitchRules.shouldShowErrorAction(
                message = "请求过于频繁，请稍后再试",
                modelCount = 0,
                clarifyBusy = false,
                modelsLoading = true,
            ),
        ).isTrue()
    }

    // ---------- FR-R12-02 对话框选项 ----------

    @Test
    fun nonVisionModelIsBlockedWhenHistoryHasImages() {
        val text = model(id = "text-model", supportsVision = false)
        val vision = model(id = "vision-model", supportsVision = true)

        val options = ModelSwitchRules.planOptions(
            models = listOf(text, vision),
            currentModelId = text.model.id,
            historyHasImages = true,
            searchActive = false,
            estimatedHistoryTokens = 0,
        )

        assertThat(options[0].enabled).isFalse()
        assertThat(options[0].blockReason).isEqualTo(ModelSwitchRules.BLOCK_NEEDS_VISION)
        assertThat(options[0].spokenLabel).contains(ModelSwitchRules.BLOCK_NEEDS_VISION)
        assertThat(options[0].selected).isTrue()

        assertThat(options[1].enabled).isTrue()
        assertThat(options[1].blockReason).isNull()
    }

    @Test
    fun nonVisionModelIsSelectableWithoutImageHistory() {
        val options = ModelSwitchRules.planOptions(
            models = listOf(model(id = "text-model", supportsVision = false)),
            currentModelId = "other",
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 0,
        )

        assertThat(options.single().enabled).isTrue()
        assertThat(options.single().selected).isFalse()
    }

    @Test
    fun toolCapabilityOnlyWarnsWhileSearchIsOn() {
        val noTools = model(id = "no-tools", supportsTools = false)

        val withSearch = ModelSwitchRules.planOptions(
            models = listOf(noTools),
            currentModelId = null,
            historyHasImages = false,
            searchActive = true,
            estimatedHistoryTokens = 0,
        ).single()
        assertThat(withSearch.enabled).isTrue()
        assertThat(withSearch.notice).isEqualTo(ModelSwitchRules.NOTICE_SEARCH_UNAVAILABLE)

        val withoutSearch = ModelSwitchRules.planOptions(
            models = listOf(noTools),
            currentModelId = null,
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 0,
        ).single()
        assertThat(withoutSearch.notice).isNull()
    }

    @Test
    fun smallContextWindowOnlyWarns() {
        val small = model(id = "small", contextWindow = 8_000)
        val large = model(id = "large", contextWindow = 200_000)

        val options = ModelSwitchRules.planOptions(
            models = listOf(small, large),
            currentModelId = null,
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 20_000,
        )

        assertThat(options[0].contextTight).isTrue()
        assertThat(options[0].enabled).isTrue()
        assertThat(options[1].contextTight).isFalse()
    }

    @Test
    fun capabilitiesAndSpokenLabelCoverNameProviderAndReason() {
        val option = ModelSwitchRules.planOptions(
            models = listOf(
                model(
                    id = "vision-tools",
                    displayName = "视觉模型",
                    providerName = "供应商甲",
                    supportsVision = true,
                    supportsTools = true,
                    supportsReasoning = true,
                ),
            ),
            currentModelId = "vision-tools",
            historyHasImages = false,
            searchActive = false,
            estimatedHistoryTokens = 0,
        ).single()

        assertThat(option.capabilities).containsExactly("视觉", "工具", "推理").inOrder()
        assertThat(option.spokenLabel).contains("视觉模型")
        assertThat(option.spokenLabel).contains("供应商甲")
        assertThat(option.spokenLabel).contains("视觉")
        assertThat(option.spokenLabel).contains("已选中")
    }

    // ---------- 历史图片与 Token 估算 ----------

    @Test
    fun historyImagesOnlyCountMessagesOnTheActiveBranch() {
        val attachments = mapOf(
            "user-1" to listOf(attachment(kind = AttachmentKind.IMAGE, messageId = "user-1")),
            "user-2" to listOf(attachment(kind = AttachmentKind.DOCUMENT, messageId = "user-2")),
        )

        assertThat(ModelSwitchRules.historyHasImages(listOf("user-1"), attachments)).isTrue()
        assertThat(ModelSwitchRules.historyHasImages(listOf("user-2"), attachments)).isFalse()
        // 不在活动分支里的图片附件不应影响判定。
        assertThat(ModelSwitchRules.historyHasImages(listOf("user-2"), attachments)).isFalse()
        assertThat(ModelSwitchRules.historyHasImages(emptyList(), attachments)).isFalse()
    }

    @Test
    fun estimatedTokensFallsBackToHistoryTokens() {
        assertThat(ModelSwitchRules.estimatedTokens(usedTokens = 1_200, historyTokens = 800))
            .isEqualTo(1_200)
        assertThat(ModelSwitchRules.estimatedTokens(usedTokens = 0, historyTokens = 800))
            .isEqualTo(800)
        assertThat(ModelSwitchRules.estimatedTokens(usedTokens = 0, historyTokens = 0))
            .isEqualTo(0)
    }

    private fun model(
        id: String,
        displayName: String = id,
        providerName: String = "供应商",
        contextWindow: Int = 128_000,
        supportsVision: Boolean = false,
        supportsTools: Boolean = true,
        supportsReasoning: Boolean = false,
    ) = EnabledModel(
        model = ModelEntity(
            id = id,
            providerId = "provider-$providerName",
            apiName = id,
            displayName = displayName,
            enabled = true,
            available = true,
            hidden = false,
            contextWindow = contextWindow,
            supportsVision = supportsVision,
            supportsTools = supportsTools,
            supportsReasoning = supportsReasoning,
            createdAt = 1,
            updatedAt = 1,
        ),
        providerName = providerName,
        providerProtocol = "openai",
    )

    private fun attachment(kind: String, messageId: String) = AttachmentEntity(
        id = "attachment-$messageId-$kind",
        messageId = messageId,
        kind = kind,
        fileName = "file",
        mimeType = "image/png",
        sizeBytes = 1,
        localPath = "/tmp/file",
        createdAt = 1,
    )
}
