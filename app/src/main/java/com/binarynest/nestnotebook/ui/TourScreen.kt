package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import kotlinx.coroutines.launch

private class TourPage(val icon: Int, val title: String, val text: String)

private val pages = listOf(
    TourPage(
        R.drawable.ic_folder, "One notebook per subject",
        "Make a notebook for each course or project. Group them in folders when the list gets long.",
    ),
    TourPage(
        R.drawable.ic_mic, "Record, or bring your own audio",
        "Recording goes on with the screen off. You can also share a sound file to Nest Notebook from another app.",
    ),
    TourPage(
        R.drawable.ic_sparkles, "Transcripts, notes and answers",
        "Add your own ElevenLabs and AI keys in Settings to get transcripts, summaries and tasks that link back to the moment they were said.",
    ),
    TourPage(
        R.drawable.ic_check, "Your recordings stay on this phone",
        "Nothing is sent anywhere until you ask for a transcript or an AI answer. There is no backup, so export what matters.",
    ),
)

@Composable
fun TourScreen(nav: Navigator) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextButton(onClick = nav.back, modifier = Modifier.align(Alignment.End)) { Text("Skip") }
        HorizontalPager(pager, Modifier.weight(1f)) { index ->
            TourPageView(pages[index])
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pages.indices.forEach { index ->
                val color = if (index == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            }
        }
        NestPrimaryButton(
            onClick = { if (last) nav.back() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (last) "Get started" else "Next", fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun TourPageView(page: TourPage) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
) {
    Text(
        page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
    val color = MaterialTheme.colorScheme.primary
    Box(
        Modifier.padding(vertical = 16.dp).size(200.dp)
            .border(1.dp, color.copy(alpha = 0.25f), CircleShape).padding(24.dp)
            .border(1.dp, color.copy(alpha = 0.5f), CircleShape).padding(24.dp)
            .clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(page.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(44.dp))
    }
    Text(
        page.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}
