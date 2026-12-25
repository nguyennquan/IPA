package com.nguyennquan.rr2autofarmer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

@Composable
private fun SettingRow(title: String, detail: String?, modifier: Modifier = Modifier, control: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
    }
    control()
}

@Composable
fun SwitchSetting(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) = SettingRow(
    title, detail, Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
) {
    Switch(
        checked, onCheckedChange = null,
        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Gold, checkedThumbColor = Palette.Night, uncheckedTrackColor = Palette.Stone, uncheckedThumbColor = Palette.Mist, uncheckedBorderColor = Palette.Mist),
    )
}

/** Chỉ lưu khi con số nằm trong khoảng cho phép; ngoài khoảng thì nói rõ khoảng đó. */
@Composable
fun NumberSetting(title: String, detail: String?, value: Int, range: IntRange, unit: String? = null, onChange: (Int) -> Unit) {
    var text by rememberSaveable(value) { mutableStateOf(value.toString()) }
    val wrong = text.toIntOrNull()?.let { it !in range } ?: true
    SettingRow(title, detail) {
        OutlinedTextField(
            text,
            { typed ->
                text = typed.filter(Char::isDigit).take(range.last.toString().length)
                text.toIntOrNull()?.takeIf { it in range && it != value }?.let(onChange)
            },
            Modifier.width(132.dp).semantics { contentDescription = title }, singleLine = true, isError = wrong,
            suffix = unit?.let { { Text(it) } },
            supportingText = if (wrong) { { Text("Từ ${range.first} đến ${range.last}") } } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = MaterialTheme.shapes.small,
        )
    }
}

@Composable
fun <T> ChoiceSetting(title: String, options: List<T>, selected: T, name: (T) -> String, detail: (T) -> String? = { null }, onSelect: (T) -> Unit) = Column(Modifier.selectableGroup().padding(vertical = 6.dp)) {
    Text(title, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyLarge)
    options.forEach { option ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(option == selected, role = Role.RadioButton) { onSelect(option) }.padding(vertical = 4.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            RadioButton(option == selected, onClick = null)
            Column {
                Text(name(option), style = MaterialTheme.typography.bodyMedium)
                detail(option)?.let { Text(it, color = Palette.Mist, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Thứ tự ba ô; chạm một ô để đưa nó lên đầu. */
@Composable
fun OrderSetting(title: String, order: List<Int>, onChange: (List<Int>) -> Unit) = Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    Text("Chạm một ô để dùng nó trước tiên.", color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        order.forEachIndexed { place, slot -> ActionButton("Ô $slot", { onChange(listOf(slot) + (order - slot)) }, weight = if (place == 0) Weight.MAIN else Weight.QUIET) }
    }
}

/** Nút mở danh sách để chọn một mục. */
@Composable
fun <T> Picker(label: String, options: List<T>, name: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        ActionButton(label, { open = true }, enabled = enabled)
        DropdownMenu(open, { open = false }) {
            options.forEach { option -> DropdownMenuItem({ Text(name(option)) }, { open = false; onPick(option) }) }
        }
    }
}
