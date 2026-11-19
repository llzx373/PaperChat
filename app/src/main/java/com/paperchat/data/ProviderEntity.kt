package com.paperchat.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val protocol: String,
    val baseUrl: String,
    val allowCleartext: Boolean = false,
    val allowInsecureTls: Boolean = false,
    val enabled: Boolean = true,
    val isDefault: Boolean = false,
    val isLocked: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val lastTestAt: Long? = null,
    val lastTestOk: Boolean? = null,
    val lastTestMessage: String? = null,
)

@Serializable
@Entity(
    tableName = "models",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("providerId"),
        Index(value = ["providerId", "apiName"], unique = true),
    ],
)
data class ModelEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val apiName: String,
    val displayName: String,
    val enabled: Boolean = false,
    val available: Boolean = true,
    val hidden: Boolean = false,
    val isDefault: Boolean = false,
    val source: String = ModelSource.FETCHED,
    val curated: Boolean = false,
    val contextWindow: Int = 128_000,
    val maxOutputTokens: Int = 8_192,
    val supportsVision: Boolean = false,
    val supportsTools: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsReasoning: Boolean = false,
    val capabilitiesOverridden: Boolean = false,
    val sortOrder: Int = 0,
    val lastSeenAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

object ModelSource {
    const val FETCHED = "fetched"
    const val CUSTOM = "custom"
}

data class EnabledModel(
    @Embedded val model: ModelEntity,
    val providerName: String,
    val providerProtocol: String,
)

/** R-08：单价编辑页要列出全部模型（含禁用、隐藏、不可用），因此不走 [EnabledModel] 的过滤。 */
data class ModelWithProvider(
    @Embedded val model: ModelEntity,
    val providerName: String,
)

data class ProviderModelCount(
    val providerId: String,
    val total: Int,
    val enabled: Int,
)
