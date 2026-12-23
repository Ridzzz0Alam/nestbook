package com.binarynest.nestnotebook.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

// The parts that the pages of a notebook, a recording and a note have in common.

@Composable
fun BigTitle(title: String, modifier: Modifier = Modifier) = Text(
    title,
    style = MaterialTheme.typography.headlineSmall,
    fontWeight = FontWeight.Bold,
    maxLines = 3,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { heading() },
)

/** Small facts with an icon, such as the date and the length. */
@Composable
fun MetaRow(vararg facts: Pair<Int, String>) = FlowRow(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    facts.forEach { (icon, text) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                painterResource(icon), contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp),
            )
            Text(
                text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DetailTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) = PrimaryScrollableTabRow(
    selectedTabIndex = selected,
    edgePadding = 8.dp,
    minTabWidth = 72.dp,
    containerColor = MaterialTheme.colorScheme.background,
    contentColor = MaterialTheme.colorScheme.primary,
    divider = { HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant) },
) {
    labels.forEachIndexed { i, label ->
        Tab(
            selected = selected == i,
            onClick = { onSelect(i) },
            selectedContentColor = MaterialTheme.colorScheme.primary,
            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            text = {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            },
        )
    }
}

fun dateAndTime(context: Context, time: Long): String = DateUtils.formatDateTime(
    context, time,
    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
)

/** There is little room above the keyboard, so headers make way for it. */
@Composable
fun keyboardOpen(): Boolean = WindowInsets.ime.getBottom(LocalDensity.current) > 0

@Composable
fun CircleAction(
    icon: Int,
    label: String,
    size: Dp = 52.dp,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) = FilledIconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.size(size),
    shape = CircleShape,
    colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = container,
        contentColor = content,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
    ),
) { Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(size * 0.44f)) }

/** Also true on a phone held sideways. */
@Composable
fun littleHeight(): Boolean = keyboardOpen() || LocalConfiguration.current.screenHeightDp < 480

/** For text inside a shape of a fixed size, which would not fit when the person enlarges text. */
@Composable
fun fixedSize(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }
