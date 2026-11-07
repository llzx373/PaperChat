package com.paperchat.data.model

import com.paperchat.data.ModelEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelFallbackTest {

    @Test
    fun picksFirstUsableModelExcludingCurrent() {
        val models = listOf(
            model("current", enabled = true, isDefault = true),
            model("disabled", enabled = false),
            model("hidden", enabled = true, hidden = true),
            model("unavailable", enabled = true, available = false),
            model("usable", enabled = true),
        )

        assertEquals("usable", ModelFallback.nextDefault(models, "current")?.id)
    }

    @Test
    fun returnsNullWhenNoOtherModelIsUsable() {
        val models = listOf(
            model("current", enabled = true, isDefault = true),
            model("disabled", enabled = false),
        )

        assertNull(ModelFallback.nextDefault(models, "current"))
    }

    private fun model(
        id: String,
        enabled: Boolean,
        hidden: Boolean = false,
        available: Boolean = true,
        isDefault: Boolean = false,
    ) = ModelEntity(
        id = id,
        providerId = "provider",
        apiName = id,
        displayName = id,
        enabled = enabled,
        available = available,
        hidden = hidden,
        isDefault = isDefault,
        createdAt = 0,
        updatedAt = 0,
    )
}
