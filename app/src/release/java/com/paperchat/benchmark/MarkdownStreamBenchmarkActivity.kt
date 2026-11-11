package com.paperchat.benchmark

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.paperchat.ui.markdown.MarkdownView
import com.paperchat.ui.theme.PaperChatTheme
import kotlinx.coroutines.delay

class MarkdownStreamBenchmarkActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PaperChatTheme(motionScale = 0f) {
                var content by remember { mutableStateOf("") }
                var resumed by remember { mutableStateOf(false) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed = true }
                LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { resumed = false }
                LaunchedEffect(resumed) {
                    if (!resumed) return@LaunchedEffect
                    val document = if (intent.getBooleanExtra(INCLUDE_MATH, false)) {
                        benchmarkMathDocument()
                    } else {
                        benchmarkDocument()
                    }
                    var end = 0
                    while (true) {
                        end = (end + 320).coerceAtMost(document.length)
                        content = document.substring(0, end)
                        if (end == document.length) end = 0
                        delay(50)
                    }
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    MarkdownView(
                        content = content,
                        streaming = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                    )
                }
            }
        }
    }

    companion object {
        const val INCLUDE_MATH = "include_math"
    }
}

private fun benchmarkDocument(): String = buildString {
    repeat(40) { index ->
        append("## Section $index\n\n")
        append("Paragraph with **bold**, *italic*, `inline code`, ")
        append("a [link](https://example.com) and citation [1]. ")
        append("Additional text to simulate a long research answer.\n\n")
        append("- first item\n- [x] done item\n- [ ] open item\n\n")
        append("| Name | Value | Notes |\n")
        append("| :-- | :-: | --: |\n")
        append("| Alpha | 12 | short |\n")
        append("| Beta | 3456 | longer note |\n\n")
        append("```kotlin\n")
        append("fun demo$index(value: Int): Int {\n")
        append("    val doubled = value * 2 // inline note\n")
        append("    return doubled + 1\n")
        append("}\n")
        append("```\n\n")
    }
}

private fun benchmarkMathDocument(): String = buildString {
    append(benchmarkDocument())
    repeat(50) { index ->
        append("Formula $index: ${'$'}x_{$index} = \\frac{$index}{2}${'$'}.\n\n")
    }
    append("${'$'}${'$'}\\int_0^\\infty e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}${'$'}${'$'}")
}
