package com.issaczerubbabel.ledgar.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Savings
import androidx.compose.ui.graphics.vector.ImageVector

/** A feature shown on the More tab. Add one entry here and More shows it; no other screen changes. */
data class MoreFeature(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String
)

object MoreFeatures {
    /** How many features get a tile on More; the rest sit behind "All features". */
    const val MAX_TILES = 4

    /** Repeating transactions with no rule opened; the Ledger's "repeats waiting" chip goes here too. */
    const val REPEATING_ROUTE = "repeating"

    val all: List<MoreFeature> = listOf(
        MoreFeature(
            id = "trips",
            title = "Trips",
            subtitle = "Split costs, settle up",
            icon = Icons.Filled.Luggage,
            route = Screen.Trips.route
        ),
        MoreFeature(
            id = "auto_capture",
            title = "Auto-capture",
            subtitle = "Bank and UPI alerts",
            icon = Icons.Filled.Notifications,
            route = Screen.CaptureSettings.route
        ),
        MoreFeature(
            id = "repeating",
            title = "Repeating",
            subtitle = "Rent, SIPs, salary",
            icon = Icons.Filled.Repeat,
            route = REPEATING_ROUTE
        ),
        MoreFeature(
            id = "funds",
            title = "Funds",
            subtitle = "Emergency, RDs, giving",
            icon = Icons.Filled.Savings,
            route = Screen.Funds.route
        ),
        MoreFeature(
            id = "splits",
            title = "Splits",
            subtitle = "Track owed shares",
            icon = Icons.AutoMirrored.Filled.CallSplit,
            route = Screen.Splits.route
        )
    )

    val tiles: List<MoreFeature> get() = all.take(MAX_TILES)
    val overflow: List<MoreFeature> get() = all.drop(MAX_TILES)
}
