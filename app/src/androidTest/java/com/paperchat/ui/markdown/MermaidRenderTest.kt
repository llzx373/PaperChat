package com.paperchat.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.caverock.androidsvg.SVG
import com.google.common.truth.Truth.assertThat
import io.merman.Merman
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.ceil

@RunWith(AndroidJUnit4::class)
class MermaidRenderTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val options =
        """{"version":3,"svg":{"pipeline":"resvg-safe","root_background_color":"transparent"}}"""

    @Test
    fun rendersFlowchartToNonEmptyBitmap() {
        val source = """
            flowchart LR
              A[输入] --> B{是否有效?}
              B -->|是| C[渲染]
              B -->|否| D[回退]
        """.trimIndent()

        val bitmap = render(source, options, "mermaid-flowchart.png")

        assertThat(bitmap.width).isGreaterThan(0)
        assertThat(bitmap.height).isGreaterThan(0)
        assertThat(hasVisiblePixels(bitmap)).isTrue()
    }

    @Test
    fun rendersSequenceWithDarkTheme() {
        val source = """
            sequenceDiagram
                participant 用户
                participant 应用
                用户->>应用: 发送问题
                应用-->>用户: 流式回答
        """.trimIndent()

        val bitmap = render(
            source,
            """{"version":3,"svg":{"pipeline":"resvg-safe"},"site_config":{"theme":"dark"}}""",
            "mermaid-sequence-dark.png",
        )

        assertThat(hasVisiblePixels(bitmap)).isTrue()
    }

    @Test
    fun parsesAndRasterizesCommonFamilies() {
        val cases = linkedMapOf(
            "flowchart" to "flowchart LR\n A[开始] --> B{判断}\n B -->|是| C[结束]",
            "sequence" to "sequenceDiagram\n participant A\n participant B\n A->>B: 请求\n B-->>A: 响应",
            "class" to "classDiagram\n class Animal {\n +String name\n +eat() void\n }\n class Dog\n Animal <|-- Dog",
            "state" to "stateDiagram-v2\n [*] --> Idle\n Idle --> Running: start\n Running --> [*]",
            "er" to "erDiagram\n CUSTOMER ||--o{ ORDER : places\n ORDER ||--|{ LINE_ITEM : contains",
            "pie" to "pie title 宠物\n \"狗\" : 3\n \"猫\" : 2",
            "gantt" to "gantt\n title 计划\n dateFormat YYYY-MM-DD\n section 设计\n 原型 :a1, 2024-01-01, 3d",
            "mindmap" to "mindmap\n root((主题))\n   分支一\n   分支二",
            "timeline" to "timeline\n title 时间线\n 2020 : 事件 A\n 2021 : 事件 B",
            "journey" to "journey\n title 一天\n section 工作\n 任务: 5: 我",
            "gitGraph" to "gitGraph\n commit\n branch dev\n checkout dev\n commit\n checkout main\n merge dev",
            "quadrant" to "quadrantChart\n title 象限\n x-axis 低 --> 高\n y-axis 低 --> 高\n A: [0.3, 0.6]",
            "xychart" to "xychart-beta\n title 销售\n x-axis [A, B]\n y-axis 0 --> 10\n bar [3, 5]",
            "sankey" to "sankey-beta\n A,B,10\n B,C,5",
            "requirement" to "requirementDiagram\n requirement req {\n id: 1\n text: 测试\n risk: low\n verifymethod: test\n }\n element e {\n type: simulation\n }\n req - satisfies -> e",
        )

        val failures = mutableListOf<String>()
        cases.forEach { (name, source) ->
            try {
                val svgText = Merman.renderSvg(source, options)
                assertThat(svgText).startsWith("<svg")
                SVG.getFromString(sanitizeMermaidSvg(svgText))
                File(context.cacheDir, "family-$name.svg").writeText(svgText)
            } catch (error: Exception) {
                failures += "$name: ${error.javaClass.simpleName}: ${error.message?.take(160)}"
            }
        }

        assertThat(failures).isEmpty()
    }

    private fun render(source: String, optionsJson: String, outputName: String): Bitmap {
        val svgText = Merman.renderSvg(source, optionsJson)
        File(context.cacheDir, outputName.replace(".png", ".svg")).writeText(svgText)
        assertThat(svgText).startsWith("<svg")
        assertThat(svgText).doesNotContain("foreignObject")
        assertThat(svgText).contains("<text")

        val svg = SVG.getFromString(sanitizeMermaidSvg(svgText))
        val (intrinsicWidth, intrinsicHeight) = mermaidSvgIntrinsicSize(svgText, svg)
        val width = ceil(intrinsicWidth * 2f).toInt().coerceAtLeast(1)
        val height = ceil(intrinsicHeight * 2f).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawPicture(svg.renderToPicture(width, height))
        File(context.cacheDir, outputName).outputStream().use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        return bitmap
    }

    private fun hasVisiblePixels(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                if (bitmap.getPixel(x, y) ushr 24 != 0) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }
}
