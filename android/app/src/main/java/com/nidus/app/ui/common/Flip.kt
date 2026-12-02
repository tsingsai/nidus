package com.nidus.app.ui.common

/**
 * 整体翻面:**一个开关**,不是三段循环。
 *
 * 规则只有两条:
 *
 *   当前全部处在「默认面」  → 全部翻到另一面
 *   有人被单独翻过          → 全部回到「默认面」
 *
 * 所以长按永远有确定的结果,也不会出现"按了没变化"的那一下
 * —— 前提是 [flippedFace] 和 [defaultFace] 不是同一个值。
 *
 * 每个页面的默认面不一样,由调用方给:
 *
 *   日视图    背面
 *   回收站    背面
 *   待办      未完成正面、已完成背面(所以默认面是逐条算的)
 *   归档      背面
 *   纪念碑谷  正面
 *
 * 返回"每一条应该在哪一面",true = 正面。
 */
fun nextAllFaces(
    current: Map<String, Boolean>,
    ids: List<String>,
    defaultFace: (String) -> Boolean,
    flippedFace: Boolean,
): Map<String, Boolean> {
    if (ids.isEmpty()) return current

    val allAtDefault = ids.all { id ->
        (current[id] ?: defaultFace(id)) == defaultFace(id)
    }

    return if (allAtDefault) {
        // 全都在默认面 → 一起翻到另一面
        ids.associateWith { flippedFace }
    } else {
        // 有人被单独翻过 → 全部归位到默认面
        ids.associateWith { defaultFace(it) }
    }
}
