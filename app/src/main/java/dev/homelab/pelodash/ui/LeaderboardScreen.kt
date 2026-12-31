package dev.homelab.pelodash.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.core.distanceUnit
import dev.homelab.pelodash.core.formatDistance
import dev.homelab.pelodash.core.formatWhole
import dev.homelab.pelodash.household.BoardMetric
import dev.homelab.pelodash.household.BoardPeriod
import dev.homelab.pelodash.household.BoardSeries
import dev.homelab.pelodash.household.HouseholdStore
import dev.homelab.pelodash.household.Standing
import dev.homelab.pelodash.household.buildBoard
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("d MMM")

private fun BoardMetric.unit(metric: Boolean) = when (this) {
    BoardMetric.Distance -> distanceUnit(metric)
    BoardMetric.Output -> "kJ"
    BoardMetric.Calories -> "kcal"
    BoardMetric.Time -> "min"
    BoardMetric.Rides -> "rides"
    BoardMetric.BestAvgPower -> "W"
}

private fun BoardMetric.format(value: Float, metric: Boolean) =
    if (this == BoardMetric.Distance) formatDistance(value, metric) else formatWhole(value)

@Composable
internal fun LeaderboardScreen(store: HouseholdStore, metric: Boolean) {
    val riders by store.riders.collectAsStateWithLifecycle()
    val rides by store.rides.collectAsStateWithLifecycle()
    var measure by rememberSaveable { mutableStateOf(BoardMetric.Distance) }
    var period by rememberSaveable { mutableStateOf(BoardPeriod.Week) }
    val today by rememberOnResume { LocalDate.now() }
    val board = remember(riders, rides, measure, period, today) {
        buildBoard(riders, rides, measure, period, today, ZoneId.systemDefault())
    }
    /** Day under the finger; the list then shows everyone's figure for that day. */
    var day by remember(measure, period) { mutableStateOf<Int?>(null) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Choices(BoardMetric.entries, measure, { it.label }) { measure = it }
        Choices(BoardPeriod.entries, period, { it.label }) { period = it }
        if (board.standings.isEmpty()) {
            Text(
                if (riders.isEmpty()) {
                    "Add riders first. Their rides then show up here."
                } else {
                    "No rides in this period yet. Pick a rider, then ride for at least a minute."
                },
                Modifier.padding(top = 32.dp), color = Palette.Muted, style = Type.Heading,
            )
            return@Column
        }
        val shownDay = day?.takeIf { it in board.series.first().points.indices }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.width(380.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    shownDay?.let { "Up to ${dayFormat.format(board.series.first().points[it].date)}" } ?: period.label,
                    color = Palette.Muted, style = Type.Heading,
                )
                LazyColumn {
                    items(board.standings, key = { it.rider.id }) { standing ->
                        val value = shownDay
                            ?.let { i -> board.series.first { it.rider.id == standing.rider.id }.points[i].value }
                            ?: standing.value
                        StandingRow(standing, measure.format(value, metric), measure.unit(metric), showRank = shownDay == null)
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    (if (measure.isTotal) "Running total, " else "Best so far, ") + measure.unit(metric),
                    color = Palette.Muted, style = Type.Heading,
                )
                BoardChart(board.series, measure, metric, shownDay, { day = it }, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun <T> Choices(all: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { item ->
            val selected = item == current
            Row(
                Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Palette.Text else Palette.Surface)
                    .selectable(selected, role = Role.RadioButton) { onPick(item) }
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label(item), color = if (selected) Palette.Background else Palette.Text, style = Type.Body, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StandingRow(standing: Standing, value: String, unit: String, showRank: Boolean) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (showRank) standing.rank.toString() else "", Modifier.width(28.dp), color = Palette.Muted, style = numerals(32))
        RiderDot(standing.rider.color, 20.dp)
        Column(Modifier.weight(1f)) {
            Text(standing.rider.name, color = Palette.Text, style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${standing.rideCount} ${if (standing.rideCount == 1) "ride" else "rides"}", color = Palette.Muted, style = Type.Small)
        }
        Row {
            Text(value, Modifier.alignByBaseline(), color = Palette.Text, style = numerals(40), maxLines = 1)
            Text(" $unit", Modifier.alignByBaseline(), color = Palette.Muted, style = Type.Small, maxLines = 1)
        }
    }
}

/** One line per rider. The standings beside it name every line and give its figure. */
@Composable
private fun BoardChart(
    series: List<BoardSeries>,
    measure: BoardMetric,
    metric: Boolean,
    day: Int?,
    onDay: (Int?) -> Unit,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer()
    val style = Type.Small.copy(color = Palette.Muted)
    val days = series.first().points
    // Scale in displayed units, so the axis lands on round numbers in km as well as miles.
    val perUnit = if (measure == BoardMetric.Distance && metric) 1.609344f else 1f
    val max = series.maxOf { s -> s.points.maxOf { it.value } } * perUnit
    val whole = measure == BoardMetric.Rides
    val step = axisStep(max).let { if (whole) it.coerceAtLeast(1f) else it }
    val steps = ceil(max / step - 0.001f).toInt().coerceAtLeast(1)
    val labels = (0..steps).map { i ->
        val v = i * step
        measurer.measure(if (v % 1f == 0f) v.toInt().toString() else "%.2f".format(v).trimEnd('0'), style)
    }
    val left = labels.maxOf { it.size.width }
    val dates = listOf(0, days.lastIndex / 2, days.lastIndex).distinct()
        .map { it to measurer.measure(dayFormat.format(days[it].date), style) }

    Canvas(
        modifier
            .semantics { contentDescription = "${measure.label} over time for each rider" }
            .pointerInput(series) {
                val start = left + 12.dp.toPx()
                val width = size.width - start - 12.dp.toPx()
                fun dayAt(x: Float) = ((x - start) / width * days.lastIndex).roundToInt().coerceIn(0, days.lastIndex)
                awaitEachGesture {
                    onDay(dayAt(awaitFirstDown().position.x))
                    do {
                        val change = awaitPointerEvent().changes.first()
                        change.consume()
                        if (change.pressed) onDay(dayAt(change.position.x))
                    } while (change.pressed)
                    onDay(null)
                }
            },
    ) {
        val startX = left + 12.dp.toPx()
        val endX = size.width - 12.dp.toPx()
        val top = labels[0].size.height / 2f
        val bottom = size.height - labels[0].size.height - 10.dp.toPx()
        fun x(i: Int) = if (days.size == 1) (startX + endX) / 2 else startX + (endX - startX) * i / days.lastIndex
        fun y(v: Float) = bottom - (bottom - top) * (v / (steps * step))

        labels.forEachIndexed { i, label ->
            val lineY = y(i * step)
            drawLine(Palette.Line, Offset(startX, lineY), Offset(endX, lineY), 1.dp.toPx())
            drawText(label, topLeft = Offset((left - label.size.width).toFloat(), lineY - label.size.height / 2f))
        }
        dates.forEach { (i, label) ->
            val textX = (x(i) - label.size.width / 2f).coerceIn(startX, size.width - label.size.width)
            drawText(label, topLeft = Offset(textX, size.height - label.size.height))
        }
        day?.let { drawLine(Palette.Muted, Offset(x(it), top), Offset(x(it), bottom), 1.dp.toPx()) }
        // Leader last, so it stays on top where lines meet.
        series.asReversed().forEach { s ->
            val path = Path()
            s.points.forEachIndexed { i, p ->
                val py = y(p.value * perUnit)
                if (i == 0) path.moveTo(x(i), py) else path.lineTo(x(i), py)
            }
            drawPath(path, s.rider.color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val at = day ?: days.lastIndex
            val dot = Offset(x(at), y(s.points[at].value * perUnit))
            drawCircle(Palette.Background, 8.dp.toPx(), dot)
            drawCircle(s.rider.color, 6.dp.toPx(), dot)
        }
    }
}
