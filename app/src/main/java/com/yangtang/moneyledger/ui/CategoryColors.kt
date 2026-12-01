package com.yangtang.moneyledger.ui

import androidx.compose.ui.graphics.Color
import com.yangtang.moneyledger.data.Category

/** 青、琥珀、珊瑚、靛、紫、绿、蓝、粉、棕、灰 —— 与冷瓷白 / 石墨 / LCD 青协调的一套色。 */
val CATEGORY_COLORS = listOf(
    Color(0xFF0E9E96), Color(0xFFE0A458), Color(0xFFC0504D), Color(0xFF5B8DEF), Color(0xFF8E7CC3),
    Color(0xFF6BBF59), Color(0xFF3F8FDD), Color(0xFFD98CB3), Color(0xFF9A6B4F), Color(0xFF9AA5B1)
)

val UncategorizedColor = Color(0xFFB8C0BC)

/** 按分类在列表里的位置稳定取色；头像、分类按钮、饼图共用。 */
fun categoryColor(categories: List<Category>, categoryId: Long?): Color {
    if (categoryId == null) return UncategorizedColor
    val idx = categories.indexOfFirst { it.id == categoryId }
    return if (idx < 0) UncategorizedColor else CATEGORY_COLORS[idx % CATEGORY_COLORS.size]
}
