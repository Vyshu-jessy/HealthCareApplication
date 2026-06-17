package com.fedflaee.smarthealth.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fedflaee.smarthealth.viewmodel.HealthViewModel
import com.fedflaee.smarthealth.data.UserProfileEntity

@Composable
fun HealthTabs(
    liveHr: Int,
    latitude: Double,
    longitude: Double,
    healthViewModel: HealthViewModel,
    profile: UserProfileEntity?,
    onProfileUpdated: (UserProfileEntity) -> Unit
) {

    val vitals by healthViewModel.simulatedVitals.collectAsState()
    val heartRate = if (liveHr > 0) liveHr else vitals.heartRate
    var selectedTab by remember { mutableStateOf(0) }
    var showProfile by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Text(
                text = "SmartHealth",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )

            ProfileIcon(profile) {
                showProfile = true
            }
        }

        if (showProfile) {
            profile?.let {
                ProfileScreen(
                    profile = it,
                    onSaveClick = { name, height, weight ->
                        val updated = it.copy(
                            name = name,
                            height = height.toInt(),
                            weight = weight.toInt()
                        )

                        healthViewModel.updateUserProfile(updated)
                        onProfileUpdated(updated)
                    },
                    onBackClick = {
                        showProfile = false
                    }
                )
            }
        } else {

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {

                Row(
                    modifier = Modifier.padding(6.dp)
                ) {

                    TabButton(
                        text = "LIVE",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )

                    TabButton(
                        text = "SIMULATION",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )

                    TabButton(
                        text = "ANALYSIS",
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            when (selectedTab) {

                0 -> LiveHeartRateScreen(liveHr)

                1 -> SimulatedVitalsScreen()

                2 -> HeartAnalysisScreen(healthViewModel)
            }

            Text(
                text = "Location: %.4f , %.4f".format(latitude, longitude),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TabButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {

    val backgroundColor =
        if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surface

    val textColor =
        if (selected) Color.White
        else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = backgroundColor,
        modifier = modifier.padding(4.dp),
        tonalElevation = if (selected) 4.dp else 0.dp
    ) {

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 12.dp)
        ) {

            Text(
                text = text,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
fun ProfileIcon(
    profile: UserProfileEntity?,
    onClick: () -> Unit
) {

    val letter =
        profile?.name?.firstOrNull()?.uppercase() ?: "U"

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(42.dp),
        shadowElevation = 6.dp
    ) {

        Box(
            contentAlignment = Alignment.Center
        ) {

            Text(
                text = letter,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
}