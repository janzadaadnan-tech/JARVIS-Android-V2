package com.jarvis.assistant.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisAmber
import com.jarvis.assistant.ui.theme.JarvisCyan
import com.jarvis.assistant.ui.theme.JarvisEmerald
import com.jarvis.assistant.ui.theme.JarvisRose
import com.jarvis.assistant.ui.theme.JarvisSurfaceBorder
import com.jarvis.assistant.update.AppUpdateManager
import com.jarvis.assistant.update.AppUpdateState
import com.jarvis.assistant.update.ReleaseInfo

@Composable
fun AppUpdatesCard(
    installedVersionName: String,
    installedVersionCode: Int,
    installedCertShort: String,
    canInstallPackages: Boolean,
    updateState: AppUpdateState,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (ReleaseInfo) -> Unit,
    onInstallUpdate: () -> Unit,
    onGrantInstallPermission: () -> Unit,
    onOpenReleasesPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, JarvisSurfaceBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = JarvisCyan,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.updates_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = JarvisCyan
                )
            }

            Text(
                text = "Installed: v$installedVersionName (Build $installedVersionCode)",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Package: com.jarvis.assistant • Signing cert: $installedCertShort",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (updateState) {
                AppUpdateState.Idle -> {
                    Text(
                        text = stringResource(R.string.updates_preserve_data_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AppUpdateState.Checking -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = JarvisCyan
                        )
                        Text(
                            text = stringResource(R.string.updates_checking),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is AppUpdateState.UpToDate -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = JarvisEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        val latestBuild = updateState.latest.versionCode?.let { " (Build $it)" }.orEmpty()
                        Text(
                            text = "You're up to date • Latest: v${updateState.latest.versionName}$latestBuild",
                            style = MaterialTheme.typography.bodyMedium,
                            color = JarvisEmerald
                        )
                    }
                }

                is AppUpdateState.UpdateAvailable -> {
                    val latest = updateState.latest
                    val buildLabel = latest.versionCode?.let { " (Build $it)" }.orEmpty()
                    val sizeLabel = AppUpdateManager.formatBytes(latest.apkSizeBytes)

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, JarvisCyan.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Update available: v${latest.versionName}$buildLabel",
                                style = MaterialTheme.typography.titleSmall,
                                color = JarvisCyan
                            )
                            Text(
                                text = "${latest.apkName} • $sizeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (latest.releaseNotes.isNotBlank()) {
                                Text(
                                    text = latest.releaseNotes.take(400),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = stringResource(R.string.updates_preserve_data_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = { onDownloadUpdate(latest) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("download_update_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.updates_download_button))
                    }
                }

                is AppUpdateState.Downloading -> {
                    val progress = if (updateState.totalBytes > 0L) {
                        (updateState.downloadedBytes.toFloat() / updateState.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else null
                    Text(
                        text = "Downloading v${updateState.latest.versionName} (${AppUpdateManager.formatBytes(updateState.downloadedBytes)} / ${AppUpdateManager.formatBytes(updateState.totalBytes)})…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = JarvisCyan
                    )
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = JarvisCyan
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = JarvisCyan
                        )
                    }
                }

                is AppUpdateState.ReadyToInstall -> {
                    val needsPerm = !canInstallPackages || updateState.needsInstallPermission
                    val certNote = when (updateState.verifiedCertMatch) {
                        true -> "Package ID and signing certificate verified."
                        false -> "Signing certificate mismatch detected."
                        null -> "Package ID and version verified. Android will verify the signature during install."
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (needsPerm) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = if (needsPerm) JarvisAmber else JarvisEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "v${updateState.latest.versionName} downloaded & ready. $certNote",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (needsPerm) JarvisAmber else JarvisEmerald
                        )
                    }
                    if (needsPerm) {
                        OutlinedButton(
                            onClick = onGrantInstallPermission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_install_permission_button")
                        ) {
                            Text(stringResource(R.string.updates_allow_install_button))
                        }
                    }
                    Button(
                        onClick = onInstallUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("install_update_button")
                    ) {
                        Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.updates_install_button))
                    }
                }

                is AppUpdateState.NoReleasesYet -> {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = JarvisAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is AppUpdateState.Error -> {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = JarvisRose,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = JarvisRose
                        )
                    }
                }
            }

            if (updateState !is AppUpdateState.Downloading) {
                Button(
                    onClick = onCheckForUpdates,
                    enabled = updateState !is AppUpdateState.Checking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("check_updates_button")
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.updates_check_button))
                }
            }

            if (updateState is AppUpdateState.NoReleasesYet || updateState is AppUpdateState.Error) {
                OutlinedButton(
                    onClick = onOpenReleasesPage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_releases_page_button")
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.updates_open_releases_button))
                }
            }
        }
    }
}
