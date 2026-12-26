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
import com.patrykandpatrick.vico.compose.cartesian.data.columnSeries
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import java.util.Locale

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
    LaunchedEffect(values) {
        val safeValues = if (values.isEmpty()) listOf(0.0) else values
        modelProducer.runTransaction {
            columnSeries { series(safeValues) }
        }
    }

    val xFormatter = remember(labels) {
        CartesianValueFormatter { _, value, _ ->
            val idx = value.toInt()
            labels.getOrElse(idx) { "" }.ifBlank { " " }
        }
    }
    val yFormatter = remember(yUnitPrefix, yUnitSuffix) {
        CartesianValueFormatter { _, value, _ ->
            val num = if (value >= 1000) String.format(Locale.ENGLISH, "%.1fk", value / 1000.0)
            else if (value == value.toLong().toDouble()) value.toLong().toString()
            else String.format(Locale.ENGLISH, "%.1f", value)
            "$yUnitPrefix$num$yUnitSuffix"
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
    LaunchedEffect(values) {
        val safeValues = if (values.size < 2) values + List(2 - values.size) { 0.0 } else values
        modelProducer.runTransaction {
            lineSeries { series(safeValues) }
        }
    }

    val xFormatter = remember(labels) {
        CartesianValueFormatter { _, value, _ ->
            val idx = value.toInt()
            labels.getOrElse(idx) { "" }.ifBlank { " " }
        }
    }
    val yFormatter = remember(yUnitPrefix, yUnitSuffix) {
        CartesianValueFormatter { _, value, _ ->
            val num = if (value >= 1000) String.format(Locale.ENGLISH, "%.1fk", value / 1000.0)
            else if (value == value.toLong().toDouble()) value.toLong().toString()
            else String.format(Locale.ENGLISH, "%.1f", value)
            "$yUnitPrefix$num$yUnitSuffix"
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
