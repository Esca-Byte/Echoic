package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppUpdateInfo
import com.example.data.model.StorageBreakdownData
import com.example.ui.theme.AlabasterWhite
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricMint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.ThemeOnPrimary
import java.util.Locale

private fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

/**
 * Storage & Cache Manager card for Settings:
 * displays live Audio Stream Cache, Artwork Cache, and Offline Downloads sizes,
 * with a 1-tap Clear Cache button that preserves offline downloads.
 */
@Composable
fun StorageCacheManagerCard(
    storage: StorageBreakdownData,
    onRefreshStorage: () -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(0.75.dp, SubtleBorder.copy(alpha = 0.75f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_storage_cache_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CyberCyan.copy(alpha = 0.14f))
                            .border(0.75.dp, CyberCyan.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Storage & Cache",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite
                        )
                        Text(
                            text = "Stream & artwork caches (keeps downloads safe)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                SoftTonalCircleIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh storage stats",
                    onClick = onRefreshStorage,
                    size = 38.dp,
                    iconSize = 18.dp,
                    containerColor = CarbonElevated
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageStatPill(
                    label = "Audio Cache",
                    value = formatCacheSize(storage.audioCacheBytes),
                    accent = CyberCyan,
                    modifier = Modifier.weight(1f)
                )
                StorageStatPill(
                    label = "Artwork",
                    value = formatCacheSize(storage.artworkCacheBytes),
                    accent = ElectricMint,
                    modifier = Modifier.weight(1f)
                )
                StorageStatPill(
                    label = "Downloads",
                    value = formatCacheSize(storage.offlineDownloadsBytes),
                    accent = AlabasterWhite,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedButton(
                onClick = onClearCache,
                enabled = !storage.isClearingCache && storage.clearableCacheBytes > 0L,
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    width = 0.75.dp,
                    color = if (storage.clearableCacheBytes > 0L) SunsetCoral.copy(alpha = 0.55f) else SubtleBorder
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (storage.clearableCacheBytes > 0L) SunsetCoral.copy(alpha = 0.10f) else CarbonElevated,
                    contentColor = if (storage.clearableCacheBytes > 0L) SunsetCoral else MutedSlate
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_clear_cache_button")
            ) {
                if (storage.isClearingCache) {
                    CircularProgressIndicator(
                        color = SunsetCoral,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clearing Cache...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (storage.clearableCacheBytes > 0L) {
                            "Clear Cache (${formatCacheSize(storage.clearableCacheBytes)})"
                        } else {
                            "Cache is Clean"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageStatPill(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CarbonElevated)
            .border(0.6.dp, SubtleBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MutedSlate,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Clean, compact Updates & Repository card for Settings.
 * Automatically checks GitHub Releases on launch and offers compact actions
 * to download a new release or open the GitHub repository.
 */
@Composable
fun AppUpdateCheckerCard(
    updateInfo: AppUpdateInfo,
    onCheckForUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repoUrl = "https://github.com/Esca-Byte/Echoic"
    val highlightAccent = if (updateInfo.isUpdateAvailable) ElectricMint else CyberCyan

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = if (updateInfo.isUpdateAvailable) 1.dp else 0.75.dp,
            color = if (updateInfo.isUpdateAvailable) ElectricMint.copy(alpha = 0.55f) else SubtleBorder.copy(alpha = 0.7f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_app_update_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(highlightAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = null,
                            tint = highlightAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (updateInfo.isUpdateAvailable) "Update Available" else "App Updates",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = AlabasterWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sizeSuffix = if (updateInfo.apkSizeBytes > 0L) {
                            " · ${formatCacheSize(updateInfo.apkSizeBytes)}"
                        } else {
                            ""
                        }
                        val statusColor = when {
                            updateInfo.isUpdateAvailable -> ElectricMint
                            !updateInfo.errorMessage.isNullOrBlank() -> SunsetCoral
                            else -> MutedSlate
                        }
                        Text(
                            text = when {
                                updateInfo.isChecking -> "v${updateInfo.currentVersionName} · Checking GitHub..."
                                updateInfo.isUpdateAvailable ->
                                    "v${updateInfo.currentVersionName} → ${updateInfo.latestVersionTag}$sizeSuffix"
                                !updateInfo.errorMessage.isNullOrBlank() ->
                                    "v${updateInfo.currentVersionName} · ${updateInfo.errorMessage}"
                                updateInfo.hasChecked -> "v${updateInfo.currentVersionName} · Up to date"
                                else -> "v${updateInfo.currentVersionName}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (updateInfo.isChecking) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(CarbonElevated)
                            .testTag("settings_check_updates_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = CyberCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    SoftTonalCircleIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Check for updates",
                        onClick = onCheckForUpdates,
                        enabled = true,
                        size = 34.dp,
                        iconSize = 16.dp,
                        inactiveTint = MutedSlate,
                        containerColor = CarbonElevated,
                        modifier = Modifier.testTag("settings_check_updates_button")
                    )
                }
            }

            if (updateInfo.isUpdateAvailable && updateInfo.releaseNotes.isNotBlank()) {
                Text(
                    text = updateInfo.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (updateInfo.isUpdateAvailable) {
                    val downloadTargetUrl = updateInfo.apkDownloadUrl.ifBlank { updateInfo.releaseUrl }
                    val ctaLabel = if (updateInfo.apkDownloadUrl.isNotBlank()) "Download APK" else "Get Update"
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(downloadTargetUrl))
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricMint,
                            contentColor = ThemeOnPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .testTag("settings_open_release_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = ctaLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onCheckForUpdates,
                        enabled = !updateInfo.isChecking,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.75.dp, SubtleBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CarbonElevated,
                            contentColor = AlabasterWhite
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (updateInfo.isChecking) "Checking..." else "Check Updates",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                val secondaryUrl = if (updateInfo.isUpdateAvailable) updateInfo.releaseUrl else repoUrl
                val secondaryLabel = if (updateInfo.isUpdateAvailable) "Release Page" else "GitHub Repo"
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(secondaryUrl))
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.75.dp, SubtleBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CarbonElevated,
                        contentColor = AlabasterWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("settings_open_repo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}
