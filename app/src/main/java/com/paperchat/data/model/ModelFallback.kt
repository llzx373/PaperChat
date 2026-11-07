package com.paperchat.data.model

import com.paperchat.data.ModelEntity

object ModelFallback {
    fun nextDefault(models: List<ModelEntity>, excludingId: String): ModelEntity? =
        models.firstOrNull { model ->
            model.id != excludingId &&
                model.enabled &&
                model.available &&
                !model.hidden
        }
}
