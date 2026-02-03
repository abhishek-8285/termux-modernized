package com.termux.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.app.ui.theme.*

@Composable
fun ModernDashboard(
    modifier: Modifier = Modifier,
    shizukuActive: Boolean = false,
    sessionCount: Int = 1,
    cpuUsage: Float = 0.24f,
    ramUsage: Float = 0.65f
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        AuraSurface.copy(alpha = 0.7f),
                        AuraDeepSlate.copy(alpha = 0.9f)
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
            .padding(24.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SYSTEM ENGINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = AuraPrimary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "Aura Dashboard",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AuraTextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            
            // Shizuku Badge
            StatusBadge(
                label = "SHIZUKU",
                isActive = shizukuActive,
                activeColor = AuraSecondary
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Stats Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatCard(
                label = "CPU USAGE",
                value = "${(cpuUsage * 100).toInt()}%",
                progress = cpuUsage,
                color = AuraPrimary,
                modifier = Modifier.weight(1f)
            )
            StatCard(
                label = "RAM USAGE",
                value = "${(ramUsage * 100).toInt()}%",
                progress = ramUsage,
                color = AuraSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Footer Info - Stacked for better fit in drawer
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoChip(label = "Sessions", value = "$sessionCount Active")
            InfoChip(label = "Engine", value = "Rust Native Core")
        }
    }
}

@Composable
fun StatCard(
    label: String,
    value: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(16.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = AuraTextSecondary)
        Text(text = value, style = MaterialTheme.typography.titleLarge, color = AuraTextPrimary, fontWeight = FontWeight.Bold)
        
        Spacer(modifier = Modifier.height(8.dp))
        
        // Progress Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(2.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(color, RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
fun StatusBadge(label: String, isActive: Boolean, activeColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(if (isActive) activeColor.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (isActive) activeColor.copy(alpha = 0.3f) else Color.Transparent, RoundedCornerShape(50.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(if (isActive) activeColor else AuraTextSecondary, RoundedCornerShape(50.dp))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) AuraTextPrimary else AuraTextSecondary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun InfoChip(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = AuraTextSecondary)
        Text(text = value, style = MaterialTheme.typography.bodySmall, color = AuraTextPrimary, fontWeight = FontWeight.Bold)
    }
}
