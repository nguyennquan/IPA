package com.nguyennquan.rr2autofarmer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

/** Khung chung của mỗi màn hình: tên, rồi nội dung cuộn dọc với bề rộng dễ đọc. */
@Composable
fun Page(title: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Column(Modifier.padding(PagePadding).widthIn(max = PageWidth).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        PageTitle(title)
        content()
    }
}

val PagePadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)

/** Rộng hơn mức này thì nhãn và nút điều khiển cách nhau quá xa để dò theo hàng. */
val PageWidth = 640.dp

@Composable
fun PageTitle(title: String) = Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)

@Composable
fun Section(title: String) = Text(title, Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Palette.Mist, style = MaterialTheme.typography.bodyMedium)

enum class Weight { MAIN, QUIET, DANGER }

@Composable
fun ActionButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, weight: Weight = Weight.QUIET, enabled: Boolean = true) = Button(
    onClick, modifier.heightIn(min = 48.dp), enabled,
    shape = MaterialTheme.shapes.medium,
    colors = ButtonDefaults.buttonColors(
        containerColor = when (weight) { Weight.MAIN -> Palette.Gold; Weight.QUIET -> Palette.Stone; Weight.DANGER -> Palette.Night },
        contentColor = when (weight) { Weight.MAIN -> Palette.Night; Weight.QUIET -> Palette.Paper; Weight.DANGER -> Palette.Ember },
        disabledContainerColor = Palette.Night, disabledContentColor = Palette.Mist.copy(alpha = 0.55f),
    ),
    border = when { !enabled -> BorderStroke(1.dp, Palette.Mortar); weight == Weight.DANGER -> BorderStroke(1.dp, Palette.Ember); else -> null },
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) { Text(label, textAlign = TextAlign.Center) }

/** Bảng kê: tên bên trái, giá trị bên phải. */
@Composable
fun Ledger(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) = Column(modifier) {
    rows.forEachIndexed { index, (name, value) ->
        if (index > 0) HorizontalDivider(color = Palette.Mortar)
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(16.dp), Alignment.Top) {
            Text(name, Modifier.weight(1f), color = Palette.Mist, style = MaterialTheme.typography.bodyMedium)
            Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/**
 * Tin báo ngắn ở đáy màn hình. Nằm đè lên nội dung thay vì chen vào giữa trang: trang không bị xô đi đúng lúc người dùng
 * sắp chạm, và tin luôn trong tầm nhìn dù đang cuộn tới đâu.
 */
@Composable
fun BoxScope.NoticeBar(text: String?) {
    if (text != null) Text(
        text,
        Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = PageWidth).fillMaxWidth()
            .background(Palette.Mortar, MaterialTheme.shapes.medium).semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 16.dp, vertical = 12.dp),
        color = Palette.Paper, style = MaterialTheme.typography.bodyMedium,
    )
}

/** Lời nhắc có việc cần làm. */
@Composable
fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}, important: Boolean = false, centered: Boolean = false) = Column(
    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
) {
    Text(
        text, color = if (important) Palette.Ember else Palette.Paper, style = MaterialTheme.typography.bodyMedium,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
    if (action != null) ActionButton(action, onAction)
}
