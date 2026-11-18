package com.paperchat.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
@Entity(tableName = "experts")
data class ExpertEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val prompt: String,
    val rules: String = ExpertRule.DEFAULT_SET,
    val builtIn: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
)

object ExpertRule {
    const val FORMAT = "FORMAT"
    const val ACCURACY = "ACCURACY"
    const val ATTACHMENTS = "ATTACHMENTS"
    const val SEARCH = "SEARCH"
    const val MAP = "MAP"
    const val CLARIFY = "CLARIFY"

    val all = listOf(FORMAT, ACCURACY, ATTACHMENTS, SEARCH, MAP, CLARIFY)
    const val DEFAULT_SET = "FORMAT,ACCURACY,ATTACHMENTS,SEARCH,MAP,CLARIFY"

    fun withClarifyDefaults(raw: String?): String {
        val value = raw.orEmpty()
        if (isEnabled(value, CLARIFY)) return normalize(value)
        return normalize(if (value.isBlank()) CLARIFY else "$value,$CLARIFY")
    }

    fun withMapDefaults(raw: String?): String {
        val value = raw.orEmpty()
        if (isEnabled(value, MAP)) return normalize(value)
        val inherited = if (isEnabled(value, SEARCH) || value.isBlank()) {
            if (value.isBlank()) MAP else "$value,$MAP"
        } else {
            value
        }
        return normalize(inherited)
    }

    fun parse(raw: String): Set<String> = raw
        .split(',')
        .map { it.trim().uppercase(Locale.ROOT) }
        .filter { it in all }
        .toSet()

    fun normalize(raw: String): String {
        val enabled = parse(raw)
        return all.filter { it in enabled }.joinToString(",")
    }

    fun isEnabled(raw: String, rule: String): Boolean = rule in parse(raw)

    fun toggle(raw: String, rule: String, enabled: Boolean): String {
        val current = parse(raw).toMutableSet()
        if (enabled) current += rule else current -= rule
        return all.filter { it in current }.joinToString(",")
    }
}
