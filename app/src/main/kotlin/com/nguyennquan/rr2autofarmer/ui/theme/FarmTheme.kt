package com.nguyennquan.rr2autofarmer.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nguyennquan.rr2autofarmer.R

/**
 * Bảng màu lấy từ tòa lâu đài ban đêm. Mỗi màu nhấn chỉ có một nghĩa: vàng là chỗ app đang đứng hoặc việc nên bấm,
 * tím ngọc là số ngọc tím, đỏ son là dừng và lỗi.
 */
object Palette {
    val Night = Color(0xFF000000)
    val Stone = Color(0xFF1F1830)
    val Mortar = Color(0xFF43365F)
    val Pearl = Color(0xFFA98BFF)
    val Gold = Color(0xFFE9B949)
    val Paper = Color(0xFFF4EFE6)
    val Mist = Color(0xFFB8AECB)
    val Ember = Color(0xFFFF7A66)
}

/** Chữ khắc kiểu Gothic, chỉ dùng cho tên màn hình và con số ngọc tím. */
val Carved = FontFamily(Font(R.font.grenze_gotisch_semibold, FontWeight.SemiBold))

/** Bộ chữ thiết kế riêng cho tiếng Việt, dùng cho mọi phần còn lại. */
private val Plain = FontFamily(Font(R.font.be_vietnam_pro_regular, FontWeight.Normal), Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold))

private val colors = darkColorScheme(
    primary = Palette.Gold, onPrimary = Palette.Night,
    secondary = Palette.Pearl, onSecondary = Palette.Night, secondaryContainer = Palette.Mortar, onSecondaryContainer = Palette.Paper,
    background = Palette.Night, onBackground = Palette.Paper,
    surface = Palette.Night, onSurface = Palette.Paper, surfaceVariant = Palette.Stone, onSurfaceVariant = Palette.Mist,
    surfaceContainerLow = Palette.Stone, surfaceContainer = Palette.Stone, surfaceContainerHigh = Palette.Stone, surfaceContainerHighest = Palette.Stone,
    outline = Palette.Mist, outlineVariant = Palette.Mortar,
    error = Palette.Ember, onError = Palette.Night,
)

private fun plain(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Plain, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val type = Typography(
    displayLarge = TextStyle(fontFamily = Carved, fontWeight = FontWeight.SemiBold, fontSize = 68.sp, lineHeight = 68.sp),
    headlineMedium = TextStyle(fontFamily = Carved, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 40.sp),
    titleLarge = plain(20, 28, FontWeight.SemiBold),
    titleMedium = plain(17, 24, FontWeight.SemiBold),
    titleSmall = plain(15, 22, FontWeight.SemiBold),
    bodyLarge = plain(16, 24),
    bodyMedium = plain(15, 22),
    bodySmall = plain(13, 19),
    labelLarge = plain(15, 20, FontWeight.SemiBold),
    labelMedium = plain(13, 18, FontWeight.SemiBold),
    labelSmall = plain(12, 16),
)

/** Góc vát như tấm biển gỗ trong lâu đài; ô nhập liệu vát ít hơn nút. */
private val shapes = Shapes(
    extraSmall = CutCornerShape(4.dp), small = CutCornerShape(5.dp), medium = CutCornerShape(8.dp), large = CutCornerShape(10.dp), extraLarge = CutCornerShape(12.dp),
)

@Composable
fun FarmTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, typography = type, shapes = shapes, content = content)
