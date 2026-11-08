package com.paperchat.feature.providers

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.network.ProviderProtocol
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddProviderPageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun createsProviderFromForm() {
        var created: ProviderInput? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                AddProviderPage(
                    saving = false,
                    error = null,
                    onBack = {},
                    onCreate = { name, protocol, baseUrl, apiKey, allowCleartext, allowInsecureTls ->
                        created = ProviderInput(
                            name = name,
                            protocol = protocol,
                            baseUrl = baseUrl,
                            apiKey = apiKey,
                            allowCleartext = allowCleartext,
                            allowInsecureTls = allowInsecureTls,
                        )
                    },
                )
            }
        }

        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("测试供应商")
        fields[1].performTextInput("https://api.example.com/v1")
        fields[2].performTextInput("secret")
        compose.onNodeWithText("保存").performClick()

        assertThat(created).isNotNull()
        assertThat(created!!.name).isEqualTo("测试供应商")
        assertThat(created!!.protocol).isEqualTo(ProviderProtocol.OPENAI)
        assertThat(created!!.baseUrl).contains("api.example.com")
        assertThat(created!!.apiKey).isEqualTo("secret")
        assertThat(created!!.allowCleartext).isFalse()
        assertThat(created!!.allowInsecureTls).isFalse()
    }

    private data class ProviderInput(
        val name: String,
        val protocol: ProviderProtocol,
        val baseUrl: String,
        val apiKey: String,
        val allowCleartext: Boolean,
        val allowInsecureTls: Boolean,
    )
}
