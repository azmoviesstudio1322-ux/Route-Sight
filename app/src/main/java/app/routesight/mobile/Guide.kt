package app.routesight.mobile

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class Step(val badge: String, val title: String, val body: String, val tag: String)

private val steps = listOf(
    Step("1", "Open the job", "In Work, choose PK-1042. The cart starts at dock A05. Follow the route to pickup M05.", "A05 → M05"),
    Step("2", "Record the pickup", "At the shelf, type M05 or tap the scan icon, then tap Confirm pickup. The movement history records the location and time.", "M05"),
    Step("3", "Hand off the product", "Follow the new route to I05. Read the location label and confirm drop-off.", "M05 → I05"),
    Step("4", "Place it in the bin", "At E09 confirm placement. Work now counts this transfer as placed.", "I05 → E09"),
    Step("◎", "Use a product photo", "In a transfer, choose Set reference photo. Later, open Photo and choose a similar image. Review the matches and open the correct transfer to see its last handoff.", "Photo"),
    Step("▦", "Scan product labels", "Show label prints a barcode and QR code for any transfer. Before pickup, Scan product label checks you have the right item.", "Label"),
    Step("!", "Resolve a mismatch", "If the shelf code differs from the assignment, check again or request a review. Open reviews appear in Profile until resolved.", "Review"),
    Step("✕", "Try a blocked aisle", "In Floor, choose Central crossing. The first pickup changes from 12 moves to 20. Select Open floor to clear it.", "G05"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Guide() {
    val pager = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    Title(t("Your first transfer"), t("Try Cable harness kits in the sample queue. Swipe through the steps."))
    HorizontalPager(pager, Modifier.fillMaxWidth().height(300.dp), contentPadding = PaddingValues(end = 36.dp), pageSpacing = 12.dp) { page ->
        val s = steps[page]
        val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
        Surface(
            color = surface, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, hairline),
            modifier = Modifier.fillMaxSize().graphicsLayer { val k = 1f - offset * .08f; scaleX = k; scaleY = k; alpha = 1f - offset * .35f },
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(forest, CircleShape), contentAlignment = Alignment.Center) {
                        Text(s.badge, color = mint, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    }
                    Spacer(Modifier.weight(1f)); Pill(t(s.tag))
                }
                Text(t(s.title), style = MaterialTheme.typography.headlineSmall, color = accent)
                Text(t(s.body), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.weight(1f))
                Text(t("Step %d of %d", page + 1, steps.size), style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(steps.size) { i ->
                val w by animateDpAsState(if (pager.currentPage == i) 20.dp else 7.dp, spring(dampingRatio = .7f), label = "guide-dot")
                Box(Modifier.height(7.dp).width(w).background(if (pager.currentPage == i) accent else track, CircleShape))
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(enabled = pager.currentPage > 0, onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) { Text(t("Previous")) }
        Button(enabled = pager.currentPage < steps.lastIndex, onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text(t("Next step")) }
    }
    Panel {
        Text(t("How tracking works"), style = MaterialTheme.typography.titleMedium, color = accent)
        Text(t("Each confirmation saves a checkpoint on this Android device. Between checkpoints the app shows the last recorded location. A photo or label scan supports a handoff but does not by itself prove where a product is."))
        Text(t("Practice uses six scored map questions from the original RouteSight sample, plus freshly generated pairs."), color = muted)
    }
}
