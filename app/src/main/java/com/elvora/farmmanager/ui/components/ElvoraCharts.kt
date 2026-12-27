package com.elvora.farmmanager.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elvora.farmmanager.ui.theme.ElvoraColors
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import java.util.Locale
import kotlin.math.roundToInt

private val ChartLabelsKey = ExtraStore.Key<List<String>>()

internal fun formatAxisLabel(labels: List<String>?, value: Double): String {
    if (labels == null || !value.isFinite()) return "-"
    val idx = value.roundToInt()
    val raw = labels.getOrNull(idx) ?: return "-"
    return raw.trim().ifEmpty { "-" }
}

internal fun formatYAxisValue(value: Double, prefix: String, suffix: String): String {
    val safe = if (value.isFinite()) value else 0.0
    val num = if (safe >= 1000.0 || safe <= -1000.0) {
        String.format(Locale.ENGLISH, "%.1fk", safe / 1000.0)
    } else if (safe == safe.toLong().toDouble()) {
        safe.toLong().toString()
    } else {
        String.format(Locale.ENGLISH, "%.1f", safe)
    }
    return "$prefix$num$suffix".ifBlank { "0" }
}

internal fun sanitizeChartSeries(values: List<Double>, minPoints: Int): List<Double> {
    val cleaned = values.map { if (it.isFinite()) it else 0.0 }
    return if (cleaned.size < minPoints) cleaned + List(minPoints - cleaned.size) { 0.0 } else cleaned
}

@Composable
fun ElvoraColumnChart(
    labels: List<String>,
    values: List<Double>,
    modifier: Modifier = Modifier,
    height: Dp = 190.dp,
    barColor: Color = ElvoraColors.ForestBright,
    yUnitPrefix: String = "",
    yUnitSuffix: String = "",
) {
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(labels, values) {
        val safeValues = sanitizeChartSeries(values, minPoints = 1)
        val safeLabels = labels.map { it.trim().ifEmpty { "-" } }
        modelProducer.runTransaction {
            columnModel { series(safeValues) }
            extras { it[ChartLabelsKey] = safeLabels }
        }
    }

    val xFormatter = remember {
        CartesianValueFormatter { context, value, _ ->
            formatAxisLabel(context.model.extraStore.getOrNull(ChartLabelsKey), value)
        }
    }
    val yFormatter = remember(yUnitPrefix, yUnitSuffix) {
        CartesianValueFormatter { _, value, _ ->
            formatYAxisValue(value, yUnitPrefix, yUnitSuffix)
        }
    }

    val column = rememberLineComponent(
        fill = Fill(barColor),
        thickness = 14.dp,
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
    )
    val axisLabel = rememberTextComponent(
        style = TextStyle(color = ElvoraColors.TextSecondary, fontSize = 10.sp),
    )

    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberColumnCartesianLayer(
                columnProvider = ColumnCartesianLayer.ColumnProvider.series(column),
            ),
            startAxis = VerticalAxis.rememberStart(label = axisLabel, valueFormatter = yFormatter),
            bottomAxis = HorizontalAxis.rememberBottom(label = axisLabel, valueFormatter = xFormatter),
        ),
        modelProducer = modelProducer,
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    )
}

@Composable
fun ElvoraLineChart(
    labels: List<String>,
    values: List<Double>,
    modifier: Modifier = Modifier,
    height: Dp = 190.dp,
    lineColor: Color = ElvoraColors.ForestGlow,
    yUnitPrefix: String = "",
    yUnitSuffix: String = "",
) {
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(labels, values) {
        val safeValues = sanitizeChartSeries(values, minPoints = 2)
        val safeLabels = labels.map { it.trim().ifEmpty { "-" } }
        modelProducer.runTransaction {
            lineModel { series(safeValues) }
            extras { it[ChartLabelsKey] = safeLabels }
        }
    }

    val xFormatter = remember {
        CartesianValueFormatter { context, value, _ ->
            formatAxisLabel(context.model.extraStore.getOrNull(ChartLabelsKey), value)
        }
    }
    val yFormatter = remember(yUnitPrefix, yUnitSuffix) {
        CartesianValueFormatter { _, value, _ ->
            formatYAxisValue(value, yUnitPrefix, yUnitSuffix)
        }
    }

    val line = LineCartesianLayer.rememberLine(
        fill = LineCartesianLayer.LineFill.single(Fill(lineColor)),
        areaFill = LineCartesianLayer.AreaFill.single(Fill(lineColor.copy(alpha = 0.16f))),
    )
    val axisLabel = rememberTextComponent(
        style = TextStyle(color = ElvoraColors.TextSecondary, fontSize = 10.sp),
    )

    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberLineCartesianLayer(
                lineProvider = LineCartesianLayer.LineProvider.series(line),
            ),
            startAxis = VerticalAxis.rememberStart(label = axisLabel, valueFormatter = yFormatter),
            bottomAxis = HorizontalAxis.rememberBottom(label = axisLabel, valueFormatter = xFormatter),
        ),
        modelProducer = modelProducer,
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    )
}
