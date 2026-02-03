package com.termux.app.ui

import androidx.compose.ui.platform.ComposeView
import com.termux.app.ui.components.ModernDashboard
import com.termux.app.ui.theme.TermuxTheme

object DashboardBridge {
    @JvmStatic
    fun setupDashboard(
        composeView: ComposeView,
        shizukuActive: Boolean,
        sessionCount: Int
    ) {
        composeView.setContent {
            TermuxTheme {
                ModernDashboard(
                    shizukuActive = shizukuActive,
                    sessionCount = sessionCount
                )
            }
        }
    }
}
