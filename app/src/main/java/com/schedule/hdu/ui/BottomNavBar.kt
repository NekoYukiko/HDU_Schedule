package com.schedule.hdu.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.hdu.R

private val NavBlue = Color(0xFF1E63F5)
private val NavGray = Color(0xFF6B7480)
private val NavBadge = Color(0xFFF5A623)

@Composable
fun BottomNavBar(
    selectedIndex: Int,
    todoBadge: Int,
    onSelectCourse: () -> Unit,
    onSelectTodo: () -> Unit,
    onSunRun: () -> Unit,
    onSettings: () -> Unit,
    onMapClick: () -> Unit,
    onCheckInClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .height(76.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .align(Alignment.Center)
                .border(1.dp, Color(0xFFE7EAF0), RoundedCornerShape(30.dp)),
            shape = RoundedCornerShape(30.dp),
            color = Color.White
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavItem(
                    label = "阳光长跑",
                    selected = selectedIndex == 0,
                    onClick = onSunRun,
                    modifier = Modifier.weight(1f),
                    icon = { color ->
                        Icon(
                            painter = painterResource(R.drawable.ic_directions_run),
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                )
                NavItem(
                    label = "课程表",
                    selected = selectedIndex == 1,
                    onClick = onSelectCourse,
                    modifier = Modifier.weight(1f),
                    icon = { color -> CalendarIcon(color, Modifier.size(24.dp)) }
                )
                Spacer(Modifier.width(100.dp))
                NavItem(
                    label = "待办",
                    selected = selectedIndex == 2,
                    onClick = onSelectTodo,
                    modifier = Modifier.weight(1f),
                    badge = todoBadge,
                    icon = { color -> ClipboardIcon(color, Modifier.size(24.dp)) }
                )
                NavItem(
                    label = "设置",
                    selected = selectedIndex == 3,
                    onClick = onSettings,
                    modifier = Modifier.weight(1f),
                    icon = { color -> SettingsIcon(color, Modifier.size(24.dp)) }
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .width(104.dp)
                .height(58.dp)
                .clip(RoundedCornerShape(29.dp))
                .background(NavBlue),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CenterNavAction(
                onClick = onMapClick,
                modifier = Modifier.weight(1f),
                icon = { MapIcon(Color.White, Modifier.size(22.dp)) }
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(Color.White.copy(alpha = 0.3f))
            )
            CenterNavAction(
                onClick = onCheckInClick,
                modifier = Modifier.weight(1f),
                icon = { CheckInIcon(Color.White, Modifier.size(22.dp)) }
            )
        }
    }
}

@Composable
private fun CenterNavAction(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon()
    }
}

@Composable
private fun CheckInIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        drawCircle(
            color = color,
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = stroke)
        )
        drawLine(
            color,
            Offset(w * 0.31f, h * 0.51f),
            Offset(w * 0.44f, h * 0.65f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color,
            Offset(w * 0.44f, h * 0.65f),
            Offset(w * 0.70f, h * 0.33f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun NavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    icon: @Composable (Color) -> Unit
) {
    val color = if (selected) NavBlue else NavGray
    val indicatorWidth by animateDpAsState(
        targetValue = if (selected) 36.dp else 0.dp,
        animationSpec = tween(durationMillis = 240),
        label = "navIndicator"
    )
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.size(28.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                icon(color)
            }
            if (badge > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 0.dp, y = (-4).dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(NavBadge),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (badge > 9) "9+" else badge.toString(),
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(Modifier.height(0.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            color = color,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
        Spacer(Modifier.height(1.dp))
        Box(
            modifier = Modifier
                .width(indicatorWidth)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) NavBlue else Color.Transparent)
        )
    }
}

@Composable
private fun CalendarIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.12f, h * 0.2f),
            size = androidx.compose.ui.geometry.Size(w * 0.76f, h * 0.68f),
            cornerRadius = CornerRadius(w * 0.12f),
            style = Stroke(stroke)
        )
        drawLine(
            color, Offset(w * 0.12f, h * 0.4f), Offset(w * 0.88f, h * 0.4f),
            strokeWidth = stroke
        )
        drawLine(color, Offset(w * 0.32f, h * 0.1f), Offset(w * 0.32f, h * 0.28f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.68f, h * 0.1f), Offset(w * 0.68f, h * 0.28f), stroke, StrokeCap.Round)
        listOf(0.3f, 0.5f, 0.7f).forEach { x ->
            drawCircle(color, radius = w * 0.035f, center = Offset(w * x, h * 0.58f))
        }
    }
}

@Composable
private fun ClipboardIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.8.dp.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.2f, h * 0.14f),
            size = androidx.compose.ui.geometry.Size(w * 0.6f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.08f),
            style = Stroke(stroke)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.36f, h * 0.06f),
            size = androidx.compose.ui.geometry.Size(w * 0.28f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.05f),
            style = Stroke(stroke)
        )
        drawLine(color, Offset(w * 0.33f, h * 0.42f), Offset(w * 0.67f, h * 0.42f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.33f, h * 0.58f), Offset(w * 0.67f, h * 0.58f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.33f, h * 0.74f), Offset(w * 0.55f, h * 0.74f), stroke, StrokeCap.Round)
    }
}

@Composable
private fun MapIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.06f, h * 0.18f)
            lineTo(w * 0.36f, h * 0.04f)
            lineTo(w * 0.64f, h * 0.2f)
            lineTo(w * 0.94f, h * 0.04f)
            lineTo(w * 0.94f, h * 0.82f)
            lineTo(w * 0.64f, h * 0.96f)
            lineTo(w * 0.36f, h * 0.8f)
            lineTo(w * 0.06f, h * 0.96f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawLine(
            color,
            Offset(w * 0.36f, h * 0.08f),
            Offset(w * 0.36f, h * 0.78f),
            strokeWidth = 1.6.dp.toPx()
        )
        drawLine(
            color,
            Offset(w * 0.64f, h * 0.22f),
            Offset(w * 0.64f, h * 0.92f),
            strokeWidth = 1.6.dp.toPx()
        )
        drawCircle(color, radius = w * 0.055f, center = Offset(w * 0.5f, h * 0.5f))
    }
}

@Composable
private fun RunningIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.1.dp.toPx()
        drawCircle(color, radius = w * 0.085f, center = Offset(w * 0.64f, h * 0.17f))
        // torso
        drawLine(
            color,
            Offset(w * 0.54f, h * 0.30f),
            Offset(w * 0.38f, h * 0.56f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // arms
        drawLine(
            color,
            Offset(w * 0.50f, h * 0.36f),
            Offset(w * 0.72f, h * 0.44f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color,
            Offset(w * 0.48f, h * 0.38f),
            Offset(w * 0.27f, h * 0.48f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // legs
        drawLine(
            color,
            Offset(w * 0.38f, h * 0.56f),
            Offset(w * 0.61f, h * 0.65f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color,
            Offset(w * 0.61f, h * 0.65f),
            Offset(w * 0.46f, h * 0.91f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color,
            Offset(w * 0.61f, h * 0.65f),
            Offset(w * 0.81f, h * 0.80f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // speed lines
        drawLine(
            color.copy(alpha = 0.55f),
            Offset(w * 0.08f, h * 0.43f),
            Offset(w * 0.23f, h * 0.43f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color.copy(alpha = 0.55f),
            Offset(w * 0.05f, h * 0.59f),
            Offset(w * 0.18f, h * 0.59f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SettingsIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val outer = w * 0.34f
        val inner = w * 0.12f
        drawCircle(color, radius = outer, center = center, style = Stroke(width = 2.dp.toPx()))
        drawCircle(color, radius = inner, center = center, style = Stroke(width = 2.dp.toPx()))
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val start = Offset(
                center.x + kotlin.math.cos(angle).toFloat() * outer,
                center.y + kotlin.math.sin(angle).toFloat() * outer
            )
            val end = Offset(
                center.x + kotlin.math.cos(angle).toFloat() * (outer + w * 0.08f),
                center.y + kotlin.math.sin(angle).toFloat() * (outer + w * 0.08f)
            )
            drawLine(color, start, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
