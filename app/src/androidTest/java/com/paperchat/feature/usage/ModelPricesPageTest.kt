package com.paperchat.feature.usage

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.ModelPrice
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelPricesPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val row = ModelPriceRow(
        providerName = "DeepSeek",
        modelApiName = "deepseek-chat",
        displayName = "DeepSeek Chat",
        historical = false,
        price = null,
    )

    @Test
    fun savingRowWritesParsedPricesAndCurrency() {
        var savedProvider: String? = null
        var savedModel: String? = null
        var savedInput: Double? = null
        var savedOutput: Double? = null
        var savedCurrency: String? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelPricesPage(
                    rows = listOf(row),
                    onBack = {},
                    onSave = { provider, model, input, output, currency ->
                        savedProvider = provider
                        savedModel = model
                        savedInput = input
                        savedOutput = output
                        savedCurrency = currency
                    },
                    onClear = { _, _ -> },
                )
            }
        }

        compose.onNodeWithText("单价").assertExists()
        compose.onNodeWithText("本地估算，不作为账单依据").assertExists()
        compose.onNodeWithText("未设置").assertExists()
        compose.onNodeWithTag("price-row-DeepSeek-deepseek-chat").performScrollTo().performClick()
        compose.onNodeWithTag("price-input-deepseek-chat").performScrollTo()
            .performTextInput("2.5")
        compose.onNodeWithTag("price-output-deepseek-chat").performScrollTo()
            .performTextInput("8")
        compose.onNodeWithText("USD").performScrollTo().performClick()
        compose.onNodeWithText("保存").performScrollTo().performClick()

        assertThat(savedProvider).isEqualTo("DeepSeek")
        assertThat(savedModel).isEqualTo("deepseek-chat")
        assertThat(savedInput).isEqualTo(2.5)
        assertThat(savedOutput).isEqualTo(8.0)
        assertThat(savedCurrency).isEqualTo("USD")
    }

    @Test
    fun clearingRowRemovesPriceAndResetsDraft() {
        var cleared: Pair<String, String>? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelPricesPage(
                    rows = listOf(
                        row.copy(
                            price = ModelPrice(
                                providerName = "DeepSeek",
                                modelApiName = "deepseek-chat",
                                inputPerMillion = 2.0,
                                outputPerMillion = 8.0,
                                currency = "CNY",
                            ),
                        ),
                    ),
                    onBack = {},
                    onSave = { _, _, _, _, _ -> },
                    onClear = { provider, model -> cleared = provider to model },
                )
            }
        }

        compose.onNodeWithText("输入 ¥2 / 输出 ¥8 / 百万 Token").assertExists()
        compose.onNodeWithTag("price-row-DeepSeek-deepseek-chat").performScrollTo().performClick()
        compose.onNodeWithTag("price-input-deepseek-chat").performTextReplacement("3")
        compose.onNodeWithText("清除").performScrollTo().performClick()

        assertThat(cleared).isEqualTo("DeepSeek" to "deepseek-chat")
    }

    @Test
    fun historicalModelIsLabelledAndSearchFilters() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                ModelPricesPage(
                    rows = listOf(
                        row,
                        ModelPriceRow(
                            providerName = "旧供应商",
                            modelApiName = "legacy-model",
                            displayName = "Legacy",
                            historical = true,
                            price = null,
                        ),
                    ),
                    onBack = {},
                    onSave = { _, _, _, _, _ -> },
                    onClear = { _, _ -> },
                )
            }
        }

        compose.onNodeWithText("旧供应商 · 历史模型").assertExists()
        compose.onNodeWithTag("model-prices-search").performTextInput("legacy")
        compose.onNodeWithText("DeepSeek Chat").assertDoesNotExist()
        compose.onNodeWithText("Legacy").assertExists()
    }
}
