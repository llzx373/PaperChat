package com.paperchat.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "citations",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class CitationEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val idx: Int,
    val title: String,
    val url: String,
    val domain: String?,
    val snippet: String?,
    val provider: String,
    val kind: String = CitationKind.WEB,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null,
    val distanceMeters: Int? = null,
    val routeJson: String? = null,
) {
    val isPlace: Boolean
        get() = kind == CitationKind.PLACE

    val isRoute: Boolean
        get() = kind == CitationKind.ROUTE
}

object CitationKind {
    const val WEB = "web"
    const val PLACE = "place"
    const val ROUTE = "route"
}
