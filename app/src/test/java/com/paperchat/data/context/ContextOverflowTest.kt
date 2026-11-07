package com.paperchat.data.context

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextOverflowTest {
    @Test
    fun detectsCommonEnglishMessages() {
        assertTrue(
            ContextOverflow.isOverflow(
                "This model's maximum context length is 128000 tokens.",
            ),
        )
        assertTrue(ContextOverflow.isOverflow("context_length_exceeded"))
        assertTrue(ContextOverflow.isOverflow("The prompt is too long for this model"))
        assertTrue(ContextOverflow.isOverflow("input is too long: 200000 tokens"))
    }

    @Test
    fun detectsChineseMessages() {
        assertTrue(ContextOverflow.isOverflow("上下文长度超出模型限制"))
        assertTrue(ContextOverflow.isOverflow("提示词过长，请缩短后重试"))
    }

    @Test
    fun ignoresUnrelatedErrors() {
        assertFalse(ContextOverflow.isOverflow(null))
        assertFalse(ContextOverflow.isOverflow(""))
        assertFalse(ContextOverflow.isOverflow("密钥无效或没有权限，请检查设置"))
        assertFalse(ContextOverflow.isOverflow("请求过于频繁，请稍后再试"))
    }
}
