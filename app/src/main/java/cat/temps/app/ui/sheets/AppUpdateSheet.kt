package cat.temps.app.ui.sheets

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cat.temps.app.BuildConfig
import cat.temps.app.R
import cat.temps.app.data.update.AppReleaseInfo
import cat.temps.app.ui.theme.TempsColors
import cat.temps.app.ui.viewmodel.AppUpdateUiState
import java.io.File
import java.util.Locale

private val CatalanLocale: Locale = Locale.forLanguageTag("ca-ES")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateSheet(
    state: AppUpdateUiState,
    onDismiss: () -> Unit,
    onRecheck: () -> Unit,
    onDownload: (AppReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRefreshPermission: () -> Unit,
    buildPermissionIntent: () -> Intent?,
    onLaunchInstaller: (File) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var autoLaunchedPath by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        onRefreshPermission()
    }

    LaunchedEffect(state) {
        if (state is AppUpdateUiState.ReadyToInstall && !state.needsPermission) {
            val path = state.apkFile.absolutePath
            if (autoLaunchedPath != path) {
                autoLaunchedPath = path
                onLaunchInstaller(state.apkFile)
            }
        } else if (state is AppUpdateUiState.Checking || state is AppUpdateUiState.Downloading) {
            autoLaunchedPath = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppleSheetBg,
        scrimColor = Color(0xAD000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Centered header matching XemaTelemetrySheet
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 44.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = TempsColors.AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.update_sheet_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_current_version_format, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White.copy(alpha = 0.56f),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.11f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.sheet_close),
                            tint = Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            when (state) {
                AppUpdateUiState.Hidden -> Unit

                AppUpdateUiState.Checking -> {
                    UpdateCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                color = TempsColors.AccentCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp),
                            )
                            Text(
                                text = stringResource(R.string.update_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TempsColors.TextSecondary,
                            )
                        }
                    }
                }

                is AppUpdateUiState.UpToDate -> {
                    UpdateCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = TempsColors.AccentGreen,
                                modifier = Modifier.size(38.dp),
                            )
                            Text(
                                text = stringResource(R.string.update_up_to_date_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = TempsColors.TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(
                                    R.string.update_up_to_date_desc,
                                    state.currentVersion,
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                ),
                                color = TempsColors.TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    PrimaryActionButton(
                        text = stringResource(R.string.update_recheck),
                        icon = Icons.Rounded.Refresh,
                        onClick = onRecheck,
                    )
                }

                is AppUpdateUiState.Available -> {
                    ReleaseDetailsCard(release = state.release)
                    PrimaryActionButton(
                        text = stringResource(R.string.update_download_install),
                        icon = Icons.Rounded.Download,
                        onClick = { onDownload(state.release) },
                    )
                }

                is AppUpdateUiState.Downloading -> {
                    val progress = if (state.totalBytes > 0L) {
                        (state.bytesRead.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    UpdateCard {
                        Text(
                            text = stringResource(R.string.update_downloading, state.release.versionName),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = TempsColors.TextPrimary,
                        )
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = TempsColors.AccentCyan,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                            )
                            val pct = (progress * 100f).toInt()
                            Text(
                                text = "${formatMb(state.bytesRead)} / ${formatMb(state.totalBytes)} MB · $pct %",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TempsColors.TextSecondary,
                            )
                        } else {
                            LinearProgressIndicator(
                                color = TempsColors.AccentCyan,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                            )
                            Text(
                                text = "${formatMb(state.bytesRead)} MB",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TempsColors.TextSecondary,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onCancelDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = TempsColors.TextPrimary,
                        ),
                    ) {
                        Text(text = stringResource(R.string.update_cancel))
                    }
                }

                is AppUpdateUiState.ReadyToInstall -> {
                    UpdateCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (state.needsPermission) {
                                    Icons.Rounded.Security
                                } else {
                                    Icons.Rounded.InstallMobile
                                },
                                contentDescription = null,
                                tint = if (state.needsPermission) {
                                    TempsColors.AccentOrange
                                } else {
                                    TempsColors.AccentGreen
                                },
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.needsPermission) {
                                        stringResource(R.string.update_permission_title)
                                    } else {
                                        stringResource(
                                            R.string.update_available_title,
                                            state.release.versionName,
                                        )
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = TempsColors.TextPrimary,
                                )
                                Text(
                                    text = if (state.needsPermission) {
                                        stringResource(R.string.update_permission_desc)
                                    } else {
                                        state.release.apkFileName
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                    ),
                                    color = TempsColors.TextSecondary,
                                )
                            }
                        }
                    }

                    if (state.needsPermission) {
                        PrimaryActionButton(
                            text = stringResource(R.string.update_permission_open),
                            icon = Icons.Rounded.Security,
                            onClick = {
                                val intent = buildPermissionIntent()
                                if (intent != null) {
                                    permissionLauncher.launch(intent)
                                }
                            },
                        )
                    } else {
                        PrimaryActionButton(
                            text = stringResource(R.string.update_install_now),
                            icon = Icons.Rounded.InstallMobile,
                            onClick = { onLaunchInstaller(state.apkFile) },
                        )
                    }
                }

                is AppUpdateUiState.Error -> {
                    UpdateCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = TempsColors.AccentOrange,
                                modifier = Modifier.size(26.dp),
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.sp,
                                ),
                                color = TempsColors.TextPrimary,
                            )
                        }
                    }

                    val retryRelease = state.retryRelease
                    if (retryRelease != null) {
                        PrimaryActionButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Rounded.Download,
                            onClick = { onDownload(retryRelease) },
                        )
                    } else {
                        PrimaryActionButton(
                            text = stringResource(R.string.action_retry),
                            icon = Icons.Rounded.Refresh,
                            onClick = onRecheck,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseDetailsCard(release: AppReleaseInfo) {
    UpdateCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.update_available_title, release.versionName),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = TempsColors.TextPrimary,
            )
            if (release.apkSizeBytes > 0L) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${formatMb(release.apkSizeBytes)} MB",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TempsColors.TextSecondary,
                    )
                }
            }
        }

        if (release.releaseNotes.isNotBlank()) {
            Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                ),
                color = TempsColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun UpdateCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppleSheetCardBg)
            .border(0.5.dp, AppleSheetCardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TempsColors.AccentCyan,
            contentColor = Color(0xFF061019),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(CatalanLocale, "%.1f", mb)
}
