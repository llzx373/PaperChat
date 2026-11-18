package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.CitationEntity
import com.paperchat.data.CitationKind
import org.junit.Test

class ConversationMapLogicTest {

    private fun citation(
        id: String = "c1",
        messageId: String = "m1",
        idx: Int = 1,
        title: String = "西湖",
        kind: String = CitationKind.PLACE,
        latitude: Double? = 30.250959,
        longitude: Double? = 120.144675,
    ) = CitationEntity(
        id = id,
        messageId = messageId,
        idx = idx,
        title = title,
        url = "https://uri.amap.com/marker?position=120.144675,30.250959",
        domain = "高德地图",
        snippet = null,
        provider = "amap",
        kind = kind,
        latitude = latitude,
        longitude = longitude,
    )

    @Test
    fun emptyCitationsMapToNothing() {
        assertThat(placesForMap(emptyList())).isEmpty()
    }

    @Test
    fun keepsOnlyPlacesWithBothCoordinates() {
        val result = placesForMap(
            listOf(
                citation(id = "web", kind = CitationKind.WEB, latitude = null, longitude = null),
                citation(id = "route", kind = CitationKind.ROUTE),
                citation(id = "noLat", latitude = null),
                citation(id = "noLng", longitude = null),
                citation(id = "ok", latitude = 30.1, longitude = 120.1),
            ),
        )

        assertThat(result.map { it.citation.id }).containsExactly("ok")
    }

    @Test
    fun sameCoordinateKeepsLatestMessage() {
        val result = placesForMap(
            listOf(
                citation(id = "first", messageId = "m1", idx = 1),
                citation(id = "second", messageId = "m2", idx = 2),
            ),
        )

        assertThat(result).hasSize(1)
        assertThat(result.single().citation.id).isEqualTo("second")
        assertThat(result.single().citation.messageId).isEqualTo("m2")
        assertThat(result.single().sourceCount).isEqualTo(2)
    }

    @Test
    fun differentCoordinatesStaySeparate() {
        val result = placesForMap(
            listOf(
                citation(id = "west lake", latitude = 30.250959, longitude = 120.144675),
                citation(id = "lingyin", latitude = 30.240937, longitude = 120.102459),
            ),
        )

        assertThat(result.map { it.citation.id }).containsExactly("west lake", "lingyin").inOrder()
        assertThat(result.map { it.sourceCount }).containsExactly(1, 1)
    }

    @Test
    fun mergedGroupKeepsPositionOfFirstAppearance() {
        val result = placesForMap(
            listOf(
                citation(id = "a1", latitude = 30.0, longitude = 120.0),
                citation(id = "b1", latitude = 31.0, longitude = 121.0),
                citation(id = "a2", latitude = 30.0, longitude = 120.0),
            ),
        )

        // 同一坐标只留最近一条（a2），但位置沿用该坐标首次出现的地方。
        assertThat(result.map { it.citation.id }).containsExactly("a2", "b1").inOrder()
        assertThat(result.map { it.sourceCount }).containsExactly(2, 1)
    }

    @Test
    fun everySourceCountsSeparately() {
        val result = placesForMap(
            listOf(
                citation(id = "a1", messageId = "m1", latitude = 30.0, longitude = 120.0),
                citation(id = "a2", messageId = "m2", latitude = 30.0, longitude = 120.0),
                citation(id = "a3", messageId = "m3", latitude = 30.0, longitude = 120.0),
            ),
        )

        assertThat(result.single().citation.id).isEqualTo("a3")
        assertThat(result.single().sourceCount).isEqualTo(3)
    }

    @Test
    fun firstMessageAboveHeaderMapsToHeaderOffset() {
        val ids = listOf("m1", "m2", "m3")

        assertThat(messageListIndex(ids, "m1", headerCount = 0)).isEqualTo(0)
        assertThat(messageListIndex(ids, "m2", headerCount = 0)).isEqualTo(1)
    }

    @Test
    fun headerItemsShiftIndex() {
        val ids = listOf("m1", "m2")

        // 空会话头部 + 省略提示各占一项时，第一条消息落在第 2 条。
        assertThat(messageListIndex(ids, "m1", headerCount = 2)).isEqualTo(2)
        assertThat(messageListIndex(ids, "m2", headerCount = 2)).isEqualTo(3)
    }

    @Test
    fun missingMessageHasNoIndex() {
        val ids = listOf("m1", "m2")

        assertThat(messageListIndex(ids, "gone", headerCount = 1)).isNull()
        assertThat(messageListIndex(emptyList(), "m1", headerCount = 0)).isNull()
    }
}
