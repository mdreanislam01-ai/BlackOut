package com.nextxdev.blackout

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nextxdev.blackout.ui.components.BlackoutIcons
import com.nextxdev.blackout.ui.theme.BlackoutColors
import com.nextxdev.blackout.ui.theme.BlackoutTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val prefs = (application as BlackoutApp).prefsManager
        val hasProximitySensor = getSystemService(SensorManager::class.java)
            ?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null

        setContent {
            BlackoutTheme {
                BlackoutHomeScreen(
                    prefs = prefs,
                    hasProximitySensor = hasProximitySensor
                )
            }
        }
    }
}

@Composable
private fun BlackoutHomeScreen(
    prefs: PrefsManager,
    hasProximitySensor: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var settings by remember { mutableStateOf(prefs.settings) }
    var serviceState by remember { mutableStateOf(OverlayService.state) }
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotificationPermission by remember {
        mutableStateOf(checkNotificationPermission(context))
    }
    var requestedNotificationOnce by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || checkNotificationPermission(context)
    }

    DisposableEffect(prefs, lifecycleOwner) {
        val prefsListener = PrefsManager.Listener { updated -> settings = updated }
        val serviceListener = OverlayService.StateListener { updated -> serviceState = updated }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasNotificationPermission = checkNotificationPermission(context)
                serviceState = OverlayService.state
                settings = prefs.settings
                BlackoutTileService.requestUpdate(context)
            }
        }

        prefs.addListener(prefsListener)
        OverlayService.addStateListener(serviceListener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            prefs.removeListener(prefsListener)
            OverlayService.removeStateListener(serviceListener)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        runCatching { context.startActivity(intent) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            hasNotificationPermission = true
            return
        }
        if (!requestedNotificationOnce) {
            requestedNotificationOnce = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = BlackoutColors.PureBlack
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .displayCutoutPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HeaderSection(
                isBlackoutActive = serviceState.isBlackoutActive,
                isServiceRunning = serviceState.isServiceRunning
            )

            QuickActionSection(
                hasOverlayPermission = hasOverlayPermission,
                isServiceRunning = serviceState.isServiceRunning,
                isBlackoutActive = serviceState.isBlackoutActive,
                onActivateNow = {
                    if (!hasOverlayPermission) {
                        Toast.makeText(context, R.string.toast_need_overlay, Toast.LENGTH_SHORT).show()
                        requestOverlayPermission()
                    } else if (serviceState.isBlackoutActive) {
                        OverlayService.deactivateBlackout(context)
                    } else {
                        OverlayService.activateBlackout(context)
                    }
                },
                onStopService = { OverlayService.stopService(context) }
            )

            PrivacyBadge()

            PermissionsCard(
                hasOverlayPermission = hasOverlayPermission,
                hasNotificationPermission = hasNotificationPermission,
                onGrantOverlay = { requestOverlayPermission() },
                onGrantNotification = { requestNotificationPermission() }
            )

            SettingsCard(title = stringResource(R.string.section_floating)) {
                ToggleRow(
                    title = stringResource(R.string.master_floating_title),
                    description = stringResource(R.string.master_floating_desc),
                    checked = settings.floatingButtonEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !hasOverlayPermission) {
                            Toast.makeText(context, R.string.toast_need_overlay, Toast.LENGTH_SHORT)
                                .show()
                            requestOverlayPermission()
                            return@ToggleRow
                        }
                        prefs.setFloatingButtonEnabled(enabled)
                        OverlayService.refreshSettings(context)
                    }
                )

                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                // Opacity slider with live mini floating button preview
                Column(modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.floating_opacity_label),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .alpha(settings.floatingButtonOpacity)
                                    .clip(CircleShape)
                                    .background(BlackoutColors.CardSurfaceElevated)
                                    .border(1.dp, BlackoutColors.AccentCyan, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BlackoutIcons.MoonLock,
                                    contentDescription = null,
                                    tint = BlackoutColors.AccentCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.format_percent,
                                    (settings.floatingButtonOpacity * 100f).roundToInt()
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = BlackoutColors.AccentCyan
                            )
                        }
                    }

                    Slider(
                        value = settings.floatingButtonOpacity,
                        onValueChange = { value ->
                            prefs.setFloatingButtonOpacity(value)
                        },
                        valueRange = OverlayLogic.MIN_BUTTON_OPACITY..OverlayLogic.MAX_BUTTON_OPACITY,
                        colors = blackoutSliderColors()
                    )
                }

                // Floating button size selector
                Text(
                    text = stringResource(R.string.floating_size_label),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        FloatingButtonSize.SMALL to stringResource(R.string.size_small),
                        FloatingButtonSize.MEDIUM to stringResource(R.string.size_medium),
                        FloatingButtonSize.LARGE to stringResource(R.string.size_large)
                    ),
                    selected = settings.floatingButtonSize,
                    onSelect = { size ->
                        prefs.setFloatingButtonSize(size)
                        if (serviceState.isServiceRunning) {
                            OverlayService.refreshSettings(context)
                        }
                    }
                )
            }

            SettingsCard(title = stringResource(R.string.section_unlock)) {
                Text(
                    text = stringResource(R.string.unlock_method_label),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        UnlockMethod.DOUBLE_TAP to stringResource(R.string.unlock_double_tap),
                        UnlockMethod.SLIDE to stringResource(R.string.unlock_slide),
                        UnlockMethod.LONG_PRESS to stringResource(R.string.unlock_long_press)
                    ),
                    selected = settings.unlockMethod,
                    onSelect = { method -> prefs.setUnlockMethod(method) }
                )

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                ToggleRow(
                    title = stringResource(R.string.toggle_hint_title),
                    description = stringResource(R.string.toggle_hint_desc),
                    checked = settings.showUnlockHint,
                    onCheckedChange = { prefs.setShowUnlockHint(it) }
                )

                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                ToggleRow(
                    title = stringResource(R.string.toggle_min_brightness_title),
                    description = stringResource(R.string.toggle_min_brightness_desc),
                    checked = settings.minBrightness,
                    onCheckedChange = { prefs.setMinBrightness(it) }
                )

                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                ToggleRow(
                    title = stringResource(R.string.toggle_haptics_title),
                    description = stringResource(R.string.toggle_haptics_desc),
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { prefs.setHapticsEnabled(it) }
                )
            }

            SettingsCard(title = stringResource(R.string.section_clock)) {
                ToggleRow(
                    title = stringResource(R.string.toggle_clock_title),
                    description = stringResource(R.string.toggle_clock_desc),
                    checked = settings.showDimClock,
                    onCheckedChange = { prefs.setShowDimClock(it) }
                )

                AnimatedVisibility(
                    visible = settings.showDimClock,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        // Tiny live preview of clock brightness on pure black
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(BlackoutColors.PureBlack)
                                .border(1.dp, BlackoutColors.CardBorder, RoundedCornerShape(12.dp))
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "12:45  •  82%",
                                color = BlackoutColors.TextPrimary.copy(alpha = settings.clockOpacity),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Light,
                                letterSpacing = 1.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.clock_opacity_label),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(
                                    R.string.format_percent,
                                    (settings.clockOpacity * 100f).roundToInt()
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = BlackoutColors.AccentCyan
                            )
                        }
                        Slider(
                            value = settings.clockOpacity,
                            onValueChange = { prefs.setClockOpacity(it) },
                            valueRange = OverlayLogic.MIN_CLOCK_OPACITY..OverlayLogic.MAX_CLOCK_OPACITY,
                            colors = blackoutSliderColors()
                        )
                    }
                }
            }

            SettingsCard(title = stringResource(R.string.section_extras)) {
                ToggleRow(
                    title = stringResource(R.string.toggle_pocket_title),
                    description = stringResource(
                        if (hasProximitySensor) {
                            R.string.toggle_pocket_desc
                        } else {
                            R.string.toggle_pocket_unavailable
                        }
                    ),
                    checked = settings.pocketModeEnabled && hasProximitySensor,
                    enabled = hasProximitySensor,
                    onCheckedChange = { enabled ->
                        if (enabled && !hasOverlayPermission) {
                            Toast.makeText(context, R.string.toast_need_overlay, Toast.LENGTH_SHORT)
                                .show()
                            requestOverlayPermission()
                            return@ToggleRow
                        }
                        prefs.setPocketModeEnabled(enabled)
                        OverlayService.refreshSettings(context)
                    }
                )

                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                ToggleRow(
                    title = stringResource(R.string.toggle_boot_title),
                    description = stringResource(R.string.toggle_boot_desc),
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = { prefs.setAutoStartOnBoot(it) }
                )

                HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)

                Text(
                    text = stringResource(R.string.sleep_timer_label),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
                )
                SegmentedOptionRow(
                    options = listOf(
                        0 to stringResource(R.string.timer_off),
                        15 to stringResource(R.string.timer_15m),
                        30 to stringResource(R.string.timer_30m),
                        60 to stringResource(R.string.timer_60m),
                        90 to stringResource(R.string.timer_90m)
                    ),
                    selected = settings.sleepTimerMinutes,
                    onSelect = { minutes -> prefs.setSleepTimerMinutes(minutes) }
                )
            }

            // Quick Settings tile tip banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BlackoutColors.AccentCyanDim.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, BlackoutColors.AccentCyan.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = BlackoutIcons.TileGrid,
                        contentDescription = null,
                        tint = BlackoutColors.AccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.tip_quick_tile),
                        style = MaterialTheme.typography.bodyMedium,
                        color = BlackoutColors.TextPrimary.copy(alpha = 0.88f)
                    )
                }
            }

            Text(
                text = stringResource(R.string.footer_version),
                style = MaterialTheme.typography.labelSmall,
                color = BlackoutColors.TextTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun HeaderSection(
    isBlackoutActive: Boolean,
    isServiceRunning: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_app_logo),
                contentDescription = stringResource(R.string.app_name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, BlackoutColors.CardBorder, RoundedCornerShape(14.dp))
            )
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        val dotColor = when {
            isBlackoutActive -> BlackoutColors.AccentCyan
            isServiceRunning -> BlackoutColors.Success
            else -> BlackoutColors.TextTertiary
        }
        val statusText = when {
            isBlackoutActive -> stringResource(R.string.tile_state_active)
            isServiceRunning -> stringResource(R.string.tile_state_ready)
            else -> stringResource(R.string.timer_off)
        }
        Surface(
            shape = CircleShape,
            color = BlackoutColors.CardSurface,
            border = BorderStroke(1.dp, BlackoutColors.CardBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = BlackoutColors.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun QuickActionSection(
    hasOverlayPermission: Boolean,
    isServiceRunning: Boolean,
    isBlackoutActive: Boolean,
    onActivateNow: () -> Unit,
    onStopService: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(
            onClick = onActivateNow,
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (hasOverlayPermission) {
                    BlackoutColors.AccentCyan
                } else {
                    BlackoutColors.CardSurfaceElevated
                },
                contentColor = if (hasOverlayPermission) {
                    androidx.compose.ui.graphics.Color(0xFF03141A)
                } else {
                    BlackoutColors.TextPrimary
                }
            ),
            contentPadding = PaddingValues(horizontal = 16.dp)
        ) {
            Icon(
                imageVector = BlackoutIcons.MoonLock,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(
                    if (isBlackoutActive) {
                        R.string.action_blackout_active
                    } else {
                        R.string.action_blackout_now
                    }
                ),
                style = MaterialTheme.typography.labelLarge,
                color = if (hasOverlayPermission) {
                    androidx.compose.ui.graphics.Color(0xFF03141A)
                } else {
                    BlackoutColors.TextPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isServiceRunning) {
            OutlinedButton(
                onClick = onStopService,
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, BlackoutColors.CardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = BlackoutColors.CardSurface,
                    contentColor = BlackoutColors.Danger
                ),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = BlackoutIcons.Power,
                    contentDescription = stringResource(R.string.action_stop_service),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PrivacyBadge() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BlackoutColors.SuccessBg.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, BlackoutColors.Success.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = BlackoutIcons.ShieldCheck,
                contentDescription = null,
                tint = BlackoutColors.Success,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(R.string.privacy_badge),
                style = MaterialTheme.typography.labelSmall,
                color = BlackoutColors.Success,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PermissionsCard(
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    onGrantOverlay: () -> Unit,
    onGrantNotification: () -> Unit
) {
    SettingsCard(title = stringResource(R.string.section_permissions)) {
        if (hasOverlayPermission && hasNotificationPermission) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(BlackoutColors.SuccessBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = BlackoutIcons.Check,
                        contentDescription = null,
                        tint = BlackoutColors.Success,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.action_all_ready),
                    style = MaterialTheme.typography.bodyLarge,
                    color = BlackoutColors.Success
                )
            }
        } else {
            PermissionRow(
                title = stringResource(R.string.perm_overlay_title),
                description = stringResource(R.string.perm_overlay_desc),
                isGranted = hasOverlayPermission,
                isRequired = true,
                onGrant = onGrantOverlay
            )
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BlackoutColors.Divider, thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))
            PermissionRow(
                title = stringResource(R.string.perm_notif_title),
                description = stringResource(R.string.perm_notif_desc),
                isGranted = hasNotificationPermission,
                isRequired = false,
                onGrant = onGrantNotification
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    isGranted: Boolean,
    isRequired: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge
                )
                StatusPill(
                    text = stringResource(
                        when {
                            isGranted -> R.string.status_granted
                            isRequired -> R.string.status_required
                            else -> R.string.status_optional
                        }
                    ),
                    color = when {
                        isGranted -> BlackoutColors.Success
                        isRequired -> BlackoutColors.Warning
                        else -> BlackoutColors.TextSecondary
                    },
                    bgColor = when {
                        isGranted -> BlackoutColors.SuccessBg
                        isRequired -> BlackoutColors.WarningBg
                        else -> BlackoutColors.CardSurfaceElevated
                    }
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (!isGranted) {
            Button(
                onClick = onGrant,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRequired) {
                        BlackoutColors.AccentCyan
                    } else {
                        BlackoutColors.CardSurfaceElevated
                    },
                    contentColor = if (isRequired) {
                        androidx.compose.ui.graphics.Color(0xFF03141A)
                    } else {
                        BlackoutColors.TextPrimary
                    }
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.action_grant),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = BlackoutColors.CardSurface,
        border = BorderStroke(1.dp, BlackoutColors.CardBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = androidx.compose.ui.graphics.Color(0xFF03141A),
                checkedTrackColor = BlackoutColors.AccentCyan,
                checkedBorderColor = BlackoutColors.AccentCyan,
                uncheckedThumbColor = BlackoutColors.TextSecondary,
                uncheckedTrackColor = BlackoutColors.CardSurfaceElevated,
                uncheckedBorderColor = BlackoutColors.CardBorder
            )
        )
    }
}

@Composable
private fun <T> SegmentedOptionRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BlackoutColors.PureBlack)
            .border(1.dp, BlackoutColors.CardBorder, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (isSelected) {
                            BlackoutColors.AccentCyanDim
                        } else {
                            androidx.compose.ui.graphics.Color.Transparent
                        }
                    )
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) {
                            BlackoutColors.AccentCyan.copy(alpha = 0.55f)
                        } else {
                            androidx.compose.ui.graphics.Color.Transparent
                        },
                        shape = RoundedCornerShape(9.dp)
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = 9.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) {
                        BlackoutColors.AccentCyan
                    } else {
                        BlackoutColors.TextSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun blackoutSliderColors() = SliderDefaults.colors(
    thumbColor = BlackoutColors.AccentCyan,
    activeTrackColor = BlackoutColors.AccentCyan,
    inactiveTrackColor = BlackoutColors.CardSurfaceElevated
)

private fun checkNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}
