package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.binarynest.nestnotebook.R

// Native iOS Inset Grouped settings system: #FFFFFF / #1C1C1E rounded cards (16dp) floating over
// #F2F2F7 / #000000 grouped canvas with crisp 0.5dp inset separators.

@Composable
fun rowColor(): Color = MaterialTheme.colorScheme.surfaceContainerLowest

@Composable
fun SettingsList(title: String, nav: Navigator, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopBar(title, nav.back, showDivider = false, centered = true) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())) {
            content()
            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable
fun SectionBand(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.7.sp),
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 24.dp, top = 22.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** An explanation on the band under a group of rows. */
@Composable
fun NoteBand(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 10.dp),
    )
}

@Composable
fun BandGap() = Spacer(Modifier.height(14.dp))

@Composable
fun RowDivider() = HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun InsetRowDivider() = HorizontalDivider(
    modifier = Modifier.background(rowColor()).padding(start = 18.dp),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant,
)

/** Inset grouped iOS card wrapping one or more rows with 0.5dp inset hairlines. */
@Composable
fun RowGroup(vararg rows: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowColor(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { index, row ->
                row()
                if (index < rows.lastIndex) InsetRowDivider()
            }
        }
    }
}

@Composable
private fun BaseRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(rowColor())
            .then(modifier)
            .heightIn(min = 54.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun RowScope.RowTitle(title: String) = Text(
    title,
    Modifier.weight(1f),
    style = MaterialTheme.typography.bodyLarge,
    fontWeight = FontWeight.Normal,
)

@Composable
private fun RowValue(value: String) {
    val looksMono = value.any { it.isDigit() } && (value.contains('$') || value.contains('s') || value.contains("MB") || value.contains("KB"))
    Text(
        value,
        style = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = if (looksMono) MonoFont else InterFont,
            fontFeatureSettings = if (looksMono) "tnum" else null,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
    )
}

/** Opens another page and shows the current [value]. */
@Composable
fun LinkRow(title: String, value: String? = null, onClick: () -> Unit) = BaseRow(Modifier.clickable(role = Role.Button, onClick = onClick)) {
    RowTitle(title)
    if (value != null) RowValue(value)
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.size(16.dp),
    )
}

@Composable
fun ValueRow(title: String, value: String) = BaseRow(Modifier.semantics(mergeDescendants = true) {}) {
    RowTitle(title)
    RowValue(value)
}

@Composable
fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) =
    BaseRow(Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        RowTitle(title)
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }

/** A large heading with an explanation, and whatever belongs under it, framed inside an iOS inset card. */
@Composable
fun DetailBlock(title: String, text: String, content: @Composable ColumnScope.() -> Unit = {}) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowColor(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

data class Choice<T>(val value: T, val title: String, val text: String?)

/** One of several options; the chosen one has a check mark and takes effect at once. */
@Composable
fun <T> ChoicePage(title: String, nav: Navigator, selected: T, onPick: (T) -> Unit, choices: List<Choice<T>>, note: String? = null) {
    SettingsList(title, nav) {
        Spacer(Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = rowColor(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .selectableGroup(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { index, choice ->
                    val chosen = choice.value == selected
                    BaseRow(Modifier.selectable(chosen, role = Role.RadioButton) { onPick(choice.value) }) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                choice.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            if (choice.text != null) {
                                Text(
                                    choice.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (chosen) {
                            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (index < choices.lastIndex) InsetRowDivider()
                }
            }
        }
        if (note != null) NoteBand(note)
    }
}
