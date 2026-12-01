package com.paperchat.data.settings

/**
 * R-16 回合导航「最少轮数」的值域。
 *
 * 放在 data 层是因为它既是持久化设置的约束，也被 `feature/chat/ConversationRounds.kt`
 * 的纯逻辑用来判断刻度是否出现；data 不能反向依赖 feature，所以约束定义在这里。
 */
const val ROUND_RAIL_MIN_ROUNDS_DEFAULT = 1
const val ROUND_RAIL_MIN_ROUNDS_MIN = 1
const val ROUND_RAIL_MIN_ROUNDS_MAX = 20

/** 把设置里的最少轮数夹回可设范围；旧版本安装没有该键时也走这里拿到默认值。 */
fun normalizeMinRounds(value: Int): Int =
    value.coerceIn(ROUND_RAIL_MIN_ROUNDS_MIN, ROUND_RAIL_MIN_ROUNDS_MAX)
