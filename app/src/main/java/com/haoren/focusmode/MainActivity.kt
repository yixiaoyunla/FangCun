package com.haoren.focusmode

import com.haoren.focusmode.model.MEDIA_VOLUME_RANGE
import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.haoren.focusmode.platform.FocusDuration
import com.haoren.focusmode.model.OFF_OVERRIDE
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.haoren.focusmode.model.DarkModePolicy
import com.haoren.focusmode.model.DeviceActions
import com.haoren.focusmode.model.RingerModePolicy
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.SoundPolicy
import com.haoren.focusmode.model.ToggleAction
import com.haoren.focusmode.model.WeeklySchedule
import com.haoren.focusmode.platform.PermissionHealth
import com.haoren.focusmode.platform.ScenarioController
import com.haoren.focusmode.platform.ScenarioSnapshot
import com.haoren.focusmode.shizuku.RepairResult
import com.haoren.focusmode.shizuku.ShizukuStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private val controller by lazy { ScenarioController.get(this) }
    private val shizuku get() = controller.shizuku
    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var revision by mutableIntStateOf(0)
    private var shizukuBusy by mutableStateOf(false)
    private var shizukuStatus by mutableStateOf(ShizukuStatus(false, false))
    private var themePreset by mutableStateOf(ThemePreset.PAPER)

    private val shizukuPermissionResult = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode != SHIZUKU_REQUEST_CODE) return@OnRequestPermissionResultListener
        mainHandler.post {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                repairPermissionsWithShizuku()
            } else {
                Toast.makeText(this, "Shizuku 授权已拒绝", Toast.LENGTH_SHORT).show()
                refresh()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themePreset = loadThemePreset(this)
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionResult)
        shizukuStatus = shizuku.status()

        setContent {
            FocusModeTheme(themePreset) {
                val currentRevision = revision
                val changes by controller.changes.collectAsState()
                val snapshot = remember(currentRevision, changes) { controller.snapshot() }
                FocusModeApp(
                    snapshot = snapshot,
                    themePreset = themePreset,
                    onThemeSelected = { selected ->
                        themePreset = selected
                        saveThemePreset(this, selected)
                    },
                    shizukuStatus = shizukuStatus,
                    shizukuBusy = shizukuBusy,
                    onStatusNotification = controller::setStatusNotification,
                    onToggleDnd = controller::toggleDndForSession,
                    onPermissionChanged = { reconcileAndRefresh("权限状态变化") },
                    onSelectMode = controller::setOverride,
                    onClearOverride = controller::clearOverride,
                    onSaveMode = controller::upsertMode,
                    onDeleteMode = controller::deleteMode,
                    onMoveTileMode = controller::moveTileMode,
                    onEnableNotifications = { openNotificationSettings() },
                    onGrantNotificationPolicy = { openNotificationPolicySettings() },
                    onGrantExactAlarm = { openExactAlarmSettings() },
                    onGrantBattery = { openBatterySettings() },
                    onRepairWithShizuku = { requestShizukuRepair() },
                )
            }
        }
    }

    private var beforeSettings: PermissionHealth? = null

    override fun onResume() {
        super.onResume()
        val previous = beforeSettings
        beforeSettings = null
        if (previous != null && previous != controller.permissionHealth()) {
            reconcileAndRefresh("系统授权已变化")
        } else refresh()
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDead = Shizuku.OnBinderDeadListener { refresh() }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionResult)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun requestShizukuRepair() {
        val status = runCatching { shizuku.status() }.getOrDefault(ShizukuStatus(false, false))
        shizukuStatus = status
        when {
            !status.running -> {
                Toast.makeText(this, "Shizuku 服务未运行", Toast.LENGTH_SHORT).show()
                refresh()
            }
            status.authorized -> repairPermissionsWithShizuku()
            else -> runCatching { Shizuku.requestPermission(SHIZUKU_REQUEST_CODE) }
                .onFailure {
                    Toast.makeText(this, "无法发起 Shizuku 授权", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun repairPermissionsWithShizuku() {
        if (shizukuBusy) return
        shizukuBusy = true
        worker.execute {
            val result = runCatching { shizuku.repair() }
                .getOrElse { RepairResult(0, listOf("Shizuku 调用失败")) }
            mainHandler.post {
                shizukuBusy = false
                reconcileAndRefresh("Shizuku 授权后复核")
                val health = controller.permissionHealth()
                val state = listOfNotNull(
                    health.notificationPolicyAccess.takeIf { it }?.let { "勿扰已允许" },
                    health.exactAlarmAllowed.takeIf { it }?.let { "精确闹钟已允许" },
                    health.notificationsAllowed.takeIf { it }?.let { "状态通知已允许" },
                ).joinToString("、").ifBlank { "请继续查看官方权限状态" }
                val failed = result.failedCommands.size
                val prefix = if (failed == 0) "Shizuku 命令已执行" else "Shizuku 已执行，$failed 项命令未成功"
                Toast.makeText(this, "$prefix；复核结果：$state", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun reconcileAndRefresh(reason: String) {
        runCatching { controller.reconcile(reason) }
        refresh()
    }

    private fun refresh() {
        shizukuStatus = runCatching { shizuku.status() }.getOrDefault(ShizukuStatus(false, false))
        revision++
    }

    private fun openNotificationPolicySettings() =
        startSettings(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    private fun openNotificationSettings() =
        startSettings(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        )

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startSettings(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.parse("package:$packageName"))
            )
        }
    }

    private fun openBatterySettings() {
        beforeSettings = controller.permissionHealth()
        if (beforeSettings?.batteryUnrestricted == true) {
            startSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            return
        }
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:$packageName"))
        if (!runCatching { startActivity(direct); true }.getOrDefault(false)) {
            startSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun startSettings(intent: Intent) {
        beforeSettings = controller.permissionHealth()
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "当前系统没有对应设置页", Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        const val SHIZUKU_REQUEST_CODE = 7301
    }
}

private enum class AppPage(val title: String) {
    SCENARIOS("专注模式"),
    SETTINGS("设置"),
    WIDGET("小部件"),
    PERMISSIONS("权限与状态"),
    THEMES("界面主题"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FocusModeApp(
    snapshot: ScenarioSnapshot,
    themePreset: ThemePreset,
    onThemeSelected: (ThemePreset) -> Unit,
    shizukuStatus: ShizukuStatus,
    shizukuBusy: Boolean,
    onStatusNotification: (Boolean) -> Unit,
    onToggleDnd: () -> Unit,
    onPermissionChanged: () -> Unit,
    onSelectMode: (String, FocusDuration) -> Unit,
    onClearOverride: () -> Unit,
    onSaveMode: (ScenarioMode) -> Unit,
    onDeleteMode: (String) -> Unit,
    onMoveTileMode: (String, Int) -> Unit,
    onEnableNotifications: () -> Unit,
    onGrantNotificationPolicy: () -> Unit,
    onGrantExactAlarm: () -> Unit,
    onGrantBattery: () -> Unit,
    onRepairWithShizuku: () -> Unit,
) {
    var editorVisible by remember { mutableStateOf(false) }
    var editingMode by remember { mutableStateOf<ScenarioMode?>(null) }
    var menu by remember { mutableStateOf<ScenarioMode?>(null) }
    var pageName by rememberSaveable { mutableStateOf(AppPage.SCENARIOS.name) }
    val page = AppPage.entries.firstOrNull { it.name == pageName } ?: AppPage.SCENARIOS
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onPermissionChanged() }
    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !snapshot.health.notificationPermission
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onEnableNotifications()
        }
    }

    val back = {
        pageName = if (page == AppPage.SETTINGS) AppPage.SCENARIOS.name else AppPage.SETTINGS.name
    }
    BackHandler(page != AppPage.SCENARIOS, onBack = back)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page.title, fontSize = 28.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (page != AppPage.SCENARIOS) IconButton(onClick = back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    if (page == AppPage.SCENARIOS) {
                        IconButton(onClick = { pageName = AppPage.SETTINGS.name }) {
                            Icon(Icons.Default.Settings, "设置", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { editingMode = null; editorVisible = true }) {
                            Icon(Icons.Default.Add, "新建专注模式", tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        }
    ) { padding ->
        when (page) {
            AppPage.SCENARIOS -> FocusHome(snapshot, shizukuStatus, onSelectMode, onClearOverride,
                onToggleDnd, { menu = it }, { pageName = AppPage.PERMISSIONS.name }, Modifier.padding(padding))
            AppPage.WIDGET -> WidgetSettings(snapshot, Modifier.padding(padding))
            AppPage.SETTINGS -> Column(
                Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Group {
                    MenuRow(Icons.Default.Widgets, "小部件", if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) "桌面与负一屏" else "常用模式") { pageName = AppPage.WIDGET.name }
                    HorizontalDivider(Modifier.padding(start = 54.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    val missing = snapshot.permissionChecks().count { !it }
                    MenuRow(Icons.Default.Security, "权限与状态", if (missing == 0) "查看" else "$missing 项待授权") {
                        pageName = AppPage.PERMISSIONS.name
                    }
                    HorizontalDivider(Modifier.padding(start = 54.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow(Icons.Default.Palette, "界面主题", themePreset.label) { pageName = AppPage.THEMES.name }
                }
                Group {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        SwitchRow("常驻通知", snapshot.state.showStatusNotification) { enabled ->
                            onStatusNotification(enabled)
                            if (enabled && !snapshot.health.notificationsAllowed) requestNotifications()
                        }
                        Text("关闭后隐藏通知栏中的情景和快捷操作，保留右侧状态栏图标。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SectionTitle("控制中心", "点击快捷磁贴时，按以下顺序循环切换")
                TileOrderPanel(snapshot.state.modes, snapshot.state.tileOrder, onMoveTileMode)
            }
            AppPage.PERMISSIONS -> PermissionPage(
                snapshot = snapshot,
                shizukuStatus = shizukuStatus,
                shizukuBusy = shizukuBusy,
                onEnableNotifications = requestNotifications,
                onGrantNotificationPolicy = onGrantNotificationPolicy,
                onGrantExactAlarm = onGrantExactAlarm,
                onGrantBattery = onGrantBattery,
                onRepairWithShizuku = onRepairWithShizuku,
                modifier = Modifier.padding(padding),
            )

            AppPage.THEMES -> ThemePage(
                themePreset = themePreset,
                onThemeSelected = onThemeSelected,
                modifier = Modifier.padding(padding),
            )
        }
    }

    menu?.let { mode ->
        var deleting by remember { mutableStateOf(false) }
        ModalBottomSheet(onDismissRequest = { menu = null }, containerColor = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(mode.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Group {
                    for ((duration, label) in listOf(FocusDuration.NEXT to "直到下次计划切换",
                        FocusDuration.HOUR to "开启 1 小时", FocusDuration.MANUAL to "直到手动关闭")) {
                        MenuRow(Icons.Default.Schedule, label) {
                            menu = null
                            onSelectMode(mode.id, duration)
                        }
                    }
                }
                Group {
                    MenuRow(Icons.Default.Edit, "编辑模式") {
                        editingMode = mode
                        menu = null
                        editorVisible = true
                    }
                    if (!mode.isPreset) MenuRow(Icons.Default.Delete, if (deleting) "确认删除" else "删除模式") {
                        if (deleting) { menu = null; onDeleteMode(mode.id) } else deleting = true
                    }
                }
            }
        }
    }

    if (editorVisible) {
        ModeEditorDialog(
            mode = editingMode,
            onDismiss = { editorVisible = false },
            onSave = {
                onSaveMode(it)
                editorVisible = false
            },
        )
    }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(content = content)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, value: String = "", action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 54.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f), fontSize = 16.sp)
        if (value.isNotEmpty()) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WidgetSettings(snapshot: ScenarioSnapshot, modifier: Modifier) {
    val modes = snapshot.state.modes
    val context = LocalContext.current
    val manager = AppWidgetManager.getInstance(context)
    var size by rememberSaveable { mutableStateOf(WidgetSize.SQUARE) }
    var favorites by remember(modes) { mutableStateOf(FocusWidget.favorites(context, modes)) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WidgetSize.entries.forEach { option ->
                val selected = option == size
                Surface(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .selectable(selected, role = Role.RadioButton) { size = option },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(option.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
        val resolution = snapshot.resolution
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp))
            .padding(12.dp), contentAlignment = Alignment.Center) {
            androidx.compose.runtime.key(size, favorites, resolution.mode?.id, resolution.overrideActive) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.size(when (size) {
                        WidgetSize.SQUARE -> DpSize(148.dp, 146.dp)
                        WidgetSize.WIDE -> DpSize(304.dp, 146.dp)
                        WidgetSize.TALL -> DpSize(148.dp, 300.dp)
                        WidgetSize.SLIM -> DpSize(304.dp, 70.dp)
                    }),
                    factory = { host ->
                        android.widget.FrameLayout(host).apply {
                            val views = FocusWidget.render(host, size, favorites, resolution)
                            addView(views.apply(host, this))
                        }
                    },
                )
            }
        }
        Text("点上方模式即可切换，再点关闭。尺寸按宽 × 高标注。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (manager.isRequestPinAppWidgetSupported) {
            Button(onClick = {
                val component = ComponentName(context, size.provider)
                if (!manager.requestPinAppWidget(component, null, null)) {
                    Toast.makeText(context, "请从桌面的小部件列表添加", Toast.LENGTH_LONG).show()
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("添加 ${size.label} 到桌面") }
        }
        if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) && manager.isRequestPinAppWidgetSupported) {
            TextButton(onClick = {
                val editor = Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setPackage("com.miui.securitycenter").putExtra("extra_pkgname", context.packageName)
                try {
                    context.startActivity(editor)
                } catch (_: android.content.ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("添加无响应？检查其他权限中的「桌面快捷方式」") }
        }
        Text(
            if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true))
                "添加到负一屏：先将 2×2 小部件添加到桌面，再长按拖到屏幕最左边，保持按住，进入负一屏后松手。要在桌面也保留一份，请先添加第二个。"
            else "也可长按桌面空白处，在小部件中查找“常用专注模式”。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle("常用模式  ${favorites.size}/4", "所有尺寸按选中顺序排列。选满后先取消一个再添加。")
        Group {
            modes.forEach { mode ->
                val index = favorites.indexOf(mode)
                val enabled = if (index < 0) favorites.size < 4 else favorites.size > 1
                Row(Modifier.fillMaxWidth().selectable(index >= 0, enabled, Role.Checkbox) {
                    favorites = if (index < 0) favorites + mode else favorites - mode
                    FocusWidget.save(context, favorites)
                }.heightIn(min = 50.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(painterResource(mode.focusIcon()), null, tint = MaterialTheme.colorScheme.primary)
                    Text(mode.name, Modifier.weight(1f), fontSize = 16.sp)
                    if (index >= 0) Text("${index + 1}", color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FocusHome(
    snapshot: ScenarioSnapshot,
    shizuku: ShizukuStatus,
    select: (String, FocusDuration) -> Unit,
    resume: () -> Unit,
    toggleDnd: () -> Unit,
    more: (ScenarioMode) -> Unit,
    permissions: () -> Unit,
    modifier: Modifier,
) {
    val current = snapshot.resolution
    val mode = current.mode
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val boundary = current.nextBoundaryEpochMillis?.let(::dateTimeLabel)
    val timing = when {
        current.overrideActive && boundary == null -> "保持至手动结束"
        current.overrideActive -> "手动保持至 $boundary"
        boundary != null -> "下次切换  $boundary"
        else -> "暂无定时"
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Group {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(50.dp).background(colors.primaryContainer, RoundedCornerShape(25.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(mode?.focusIcon() ?: R.drawable.ic_off), null, Modifier.size(28.dp), tint = colors.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(mode?.name ?: "未开启", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(timing, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("系统外观", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Text(if (dark) "深色" else "浅色", fontSize = 15.sp)
                }
            }
            if (mode?.useSystemDnd == true && snapshot.health.notificationPolicyAccess) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SwitchRow("本次勿扰", current.dndModeId(snapshot.state) != null) { toggleDnd() }
                }
            }
            if (current.overrideActive) TextButton(onClick = resume, modifier = Modifier.fillMaxWidth()) {
                Text("恢复按计划运行")
            }
        }
        val warning = when {
            !snapshot.health.exactAlarmAllowed -> "允许精确闹钟以准时切换"
            mode?.useSystemDnd == true && !snapshot.health.notificationPolicyAccess -> "允许勿扰规则访问"
            !shizuku.authorized -> "连接 Shizuku 以同步外观和设备"
            snapshot.alarmMessage.startsWith("设备动作未完成") ||
                snapshot.alarmMessage.startsWith("系统勿扰规则同步失败") -> snapshot.alarmMessage
            else -> null
        }
        if (warning != null) Group { MenuRow(Icons.Default.Warning, warning, action = permissions) }
        Text("轻点切换，再点关闭", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        Group {
            snapshot.state.modes.forEachIndexed { index, item ->
                val active = mode?.id == item.id
                val interaction = remember(item.id) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed) 0.975f else 1f, tween(120), label = "按压")
                if (index != 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.outlineVariant)
                Row(Modifier.fillMaxWidth().background(if (active) colors.primaryContainer else colors.surface),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).scale(scale).selectable(active, interaction, null, role = Role.Button) {
                        select(if (active) OFF_OVERRIDE else item.id, FocusDuration.NEXT)
                    }.heightIn(min = 68.dp).padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        val tint = when (item.id) {
                            "sleep" -> Color(0xFF19A99D)
                            "preset_focus", "preset_gaming" -> Color(0xFF9665E8)
                            "preset_fitness", "preset_driving" -> Color(0xFF249C59)
                            "preset_reading", "preset_leisure" -> Color(0xFFE78A18)
                            "preset_media" -> Color(0xFFE5506B)
                            else -> colors.primary
                        }
                        Box(Modifier.size(34.dp).background(tint, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(item.focusIcon()), null, Modifier.size(21.dp), tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val appearance = if (item.darkModePolicy == DarkModePolicy.UNCHANGED) "" else " · " + darkModeLabel(item.darkModePolicy)
                            Text(scheduleSummary(item) + appearance, color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                        if (active) Icon(Icons.Default.Check, "已开启", tint = colors.primary)
                    }
                    IconButton(onClick = { more(item) }) { Icon(Icons.Default.MoreHoriz, "更多${item.name}", tint = colors.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun PermissionPage(
    snapshot: ScenarioSnapshot,
    shizukuStatus: ShizukuStatus,
    shizukuBusy: Boolean,
    onEnableNotifications: () -> Unit,
    onGrantNotificationPolicy: () -> Unit,
    onGrantExactAlarm: () -> Unit,
    onGrantBattery: () -> Unit,
    onRepairWithShizuku: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        PermissionOverview(snapshot.permissionChecks(), shizukuStatus)
        if (!snapshot.health.notificationPolicyAccess ||
            (snapshot.state.showStatusNotification && !snapshot.health.notificationsAllowed)
        ) {
            PermissionWarning(snapshot.health)
        }

        SectionTitle("系统授权", "使用 Android 官方设置页授予权限")
        PermissionSection(
            health = snapshot.health,
            showStatusNotification = snapshot.state.showStatusNotification,
            shizukuStatus = shizukuStatus,
            shizukuBusy = shizukuBusy,
            onEnableNotifications = onEnableNotifications,
            onGrantNotificationPolicy = onGrantNotificationPolicy,
            onGrantExactAlarm = onGrantExactAlarm,
            onGrantBattery = onGrantBattery,
            onRepairWithShizuku = onRepairWithShizuku,
        )

        Diagnostics(snapshot)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                "小米系统还需在系统管家中确认自启动与省电策略。此处只展示 Android 官方接口返回的状态。",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ThemePage(
    themePreset: ThemePreset,
    onThemeSelected: (ThemePreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        SectionTitle("配色主题", "切换后立即保存，明暗外观跟随系统")
        ThemePicker(
            selected = themePreset,
            onSelect = onThemeSelected,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ThemePicker(
    selected: ThemePreset,
    onSelect: (ThemePreset) -> Unit,
) {
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ThemePreset.entries.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { preset ->
                    ThemeCard(
                        preset = preset,
                        selected = preset == selected,
                        onClick = { onSelect(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeCard(
    preset: ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 128.dp)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            ),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        border = BorderStroke(
            1.dp,
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                preset.previewColors.forEach { color ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(color),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    preset.label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "当前主题",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun TileOrderPanel(
    modes: List<ScenarioMode>,
    tileOrder: List<String>,
    onMove: (String, Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            tileOrder.forEachIndexed { index, modeId ->
                val name = modes.firstOrNull { it.id == modeId }?.name ?: return@forEachIndexed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = (index + 1).toString().padStart(2, '0'),
                        modifier = Modifier.width(34.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    IconButton(
                        onClick = { onMove(modeId, -1) },
                        enabled = index > 0,
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "上移")
                    }
                    IconButton(
                        onClick = { onMove(modeId, 1) },
                        enabled = index < tileOrder.lastIndex,
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "下移")
                    }
                }
                if (index < tileOrder.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionOverview(
    checks: List<Boolean>,
    shizukuStatus: ShizukuStatus,
) {
    val ready = checks.count { it }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "$ready / ${checks.size}",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (ready == checks.size) "系统权限已就绪" else "需要授权", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (ready == checks.size) "必需权限均已通过系统接口确认" else "仍有授权项需要完成",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (ready > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ready.toFloat() / checks.size)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusTag("系统授权 $ready/${checks.size}", highlighted = ready == checks.size)
                StatusTag(
                    when {
                        !shizukuStatus.running -> "Shizuku 未运行"
                        !shizukuStatus.authorized -> "Shizuku 待授权"
                        else -> "Shizuku 已连接"
                    },
                    highlighted = shizukuStatus.authorized,
                )
            }
        }
    }
}

@Composable
private fun StatusTag(
    text: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (highlighted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PermissionWarning(health: PermissionHealth) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    !health.notificationPolicyAccess -> "需要授予“勿扰权限访问”，才能让情景控制系统声音。"
                    else -> "开启常驻通知需要允许本应用发送通知。"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PermissionSection(
    health: PermissionHealth,
    showStatusNotification: Boolean,
    shizukuStatus: ShizukuStatus,
    shizukuBusy: Boolean,
    onEnableNotifications: () -> Unit,
    onGrantNotificationPolicy: () -> Unit,
    onGrantExactAlarm: () -> Unit,
    onGrantBattery: () -> Unit,
    onRepairWithShizuku: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PermissionRow(
            title = "勿扰规则访问",
            detail = "允许本应用创建并切换自己的系统勿扰规则",
            granted = health.notificationPolicyAccess,
            action = "去授权",
            onAction = onGrantNotificationPolicy,
        )
        if (showStatusNotification) {
            PermissionRow(
                title = "常驻通知",
                detail = "在通知栏查看和切换情景",
                granted = health.notificationsAllowed,
                action = "去允许",
                onAction = onEnableNotifications,
            )
        }
        PermissionRow(
            title = "精确闹钟",
            detail = "保证分钟级切换；未授权时退回系统近似调度",
            granted = health.exactAlarmAllowed,
            action = "去允许",
            onAction = onGrantExactAlarm,
        )
        PermissionRow(
            title = "省电白名单",
            detail = "降低深度休眠与后台限制造成延迟的概率",
            granted = health.batteryUnrestricted,
            action = "去设置",
            onAction = onGrantBattery,
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Shizuku 批量补齐", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "可选增强，不替代标准系统授权",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusTag(
                        text = when {
                            !shizukuStatus.running -> "未运行"
                            !shizukuStatus.authorized -> "待授权"
                            else -> "已连接"
                        },
                        highlighted = shizukuStatus.authorized,
                    )
                }
                Text(
                    when {
                        !shizukuStatus.running -> "服务未运行；标准系统授权不受影响"
                        !shizukuStatus.authorized -> "服务已运行，尚未授权给本应用"
                        else -> "连接正常；只执行固定的权限白名单命令"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shizukuBusy) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onRepairWithShizuku,
                        enabled = shizukuStatus.running,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (shizukuStatus.authorized) "补齐权限" else "连接并授权")
                    }
                }
                Text(
                    "Shizuku 用于系统外观、设备动作和右侧状态栏图标。系统可能因空间不足隐藏图标。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    granted: Boolean,
    action: String,
    onAction: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (granted) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (granted) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.Warning
                        },
                        contentDescription = null,
                        modifier = Modifier.size(21.dp),
                        tint = if (granted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                StatusTag(
                    text = if (granted) "已就绪" else "待授权",
                    highlighted = granted,
                )
            }
            if (granted) {
                TextButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text("管理授权") }
            } else {
                FilledTonalButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(action)
                }
            }
        }
    }
}

@Composable
private fun Diagnostics(snapshot: ScenarioSnapshot) {
    val lastTime = snapshot.state.lastReconcileEpochMillis?.let(::dateTimeLabel) ?: "尚未校准"
    val nextTime = snapshot.resolution.nextBoundaryEpochMillis?.let(::dateTimeLabel) ?: "无"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("运行状态", "最近一次对账与下一次计划")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row {
                    Text(
                        "最近校准",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(lastTime, style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    Text(
                        "下一次切换",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(nextTime, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    snapshot.alarmMessage.ifBlank { "尚未记录校准结果" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ModeEditorDialog(
    mode: ScenarioMode?,
    onDismiss: () -> Unit,
    onSave: (ScenarioMode) -> Unit,
) {
    val fallbackSchedule = WeeklySchedule()
    val initialSchedule = mode?.schedule ?: fallbackSchedule
    var name by remember(mode?.id) { mutableStateOf(mode?.name.orEmpty()) }
    var scheduleEnabled by remember(mode?.id) { mutableStateOf(mode?.scheduleEnabled ?: false) }
    var days by remember(mode?.id) { mutableStateOf(initialSchedule.days) }
    var startMinute by remember(mode?.id) { mutableIntStateOf(initialSchedule.startMinute) }
    var endMinute by remember(mode?.id) { mutableIntStateOf(initialSchedule.endMinute) }
    var leadText by remember(mode?.id) { mutableStateOf(initialSchedule.leadMinutes.toString()) }
    var priorityText by remember(mode?.id) { mutableStateOf((mode?.priority ?: 100).toString()) }
    var policy by remember(mode?.id) { mutableStateOf(mode?.policy ?: SoundPolicy()) }
    var useSystemDnd by remember(mode?.id) { mutableStateOf(mode?.useSystemDnd ?: true) }
    var darkModePolicy by remember(mode?.id) {
        mutableStateOf(mode?.darkModePolicy ?: DarkModePolicy.UNCHANGED)
    }
    var deviceActions by remember(mode?.id) {
        mutableStateOf(mode?.deviceActions ?: DeviceActions())
    }
    var adjustBrightness by remember(mode?.id) {
        mutableStateOf(mode?.deviceActions?.brightnessPercent != null)
    }
    var brightness by remember(mode?.id) {
        mutableIntStateOf(mode?.deviceActions?.brightnessPercent ?: 50)
    }
    var adjustMediaVolume by remember(mode?.id) {
        mutableStateOf(mode?.deviceActions?.mediaVolumePercent != null)
    }
    var mediaVolume by remember(mode?.id) {
        mutableIntStateOf(mode?.deviceActions?.mediaVolumePercent ?: 50)
    }
    var useNightEffects by remember(mode?.id) { mutableStateOf(mode?.useNightEffects ?: false) }
    val hotspotEnabled = deviceActions.hotspot == ToggleAction.ON
    val hotspotSsidValid = deviceActions.hotspotSsid.isNotBlank() &&
        deviceActions.hotspotSsid.toByteArray(Charsets.UTF_8).size <= 32 &&
        deviceActions.hotspotSsid.none { it.isISOControl() }
    val hotspotPasswordValid = deviceActions.hotspotPassword.length in 8..63 &&
        deviceActions.hotspotPassword.all { it.code in 32..126 }
    val customHotspotEnabled = Build.VERSION.SDK_INT < 36
    val hotspotValid = !hotspotEnabled || !customHotspotEnabled ||
        (hotspotSsidValid && hotspotPasswordValid)

    var section by remember { mutableStateOf("") }
    val close = { if (section.isEmpty()) onDismiss() else section = "" }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.94f), shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = close) { Text(if (section.isEmpty()) "取消" else "返回") }
                    Text(section.ifEmpty { if (mode == null) "新建模式" else "编辑模式" },
                        Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = {
                            val savedDeviceActions = deviceActions.copy(
                                brightnessPercent = if (adjustBrightness) brightness else null,
                                mediaVolumePercent = if (adjustMediaVolume) mediaVolume else null,
                            )
                            onSave(
                                ScenarioMode(
                                    id = mode?.id ?: "custom_${UUID.randomUUID()}",
                                    name = name.trim(),
                                    scheduleEnabled = scheduleEnabled,
                                    schedule = WeeklySchedule(
                                        days = days,
                                        startMinute = startMinute,
                                        endMinute = endMinute,
                                        leadMinutes = leadText.toIntOrNull()?.coerceIn(0, 240) ?: 0,
                                    ),
                                    priority = priorityText.toIntOrNull()?.coerceIn(0, 1000) ?: 100,
                                    policy = policy,
                                    useSystemDnd = useSystemDnd,
                                    darkModePolicy = darkModePolicy,
                                    deviceActions = savedDeviceActions,
                                    useNightEffects = useNightEffects,
                                    isPreset = mode?.isPreset ?: false,
                                )
                            )
                        },
                        enabled = name.isNotBlank() &&
                            (!scheduleEnabled || days.isNotEmpty()) &&
                            hotspotValid,
                    ) {
                        Text("保存")
                    }
                }
                androidx.compose.runtime.key(section) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (section.isEmpty()) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("情景名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Group {
                                MenuRow(Icons.Default.Schedule, "自动开启",
                                    if (scheduleEnabled) "${minuteLabel(startMinute)}–${minuteLabel(endMinute)}" else "关闭") { section = "自动开启" }
                                MenuRow(Icons.Default.Notifications, "勿扰与声音", if (useSystemDnd) "开启" else "关闭") { section = "勿扰与声音" }
                                MenuRow(Icons.Default.Palette, "系统外观", darkModeLabel(darkModePolicy)) { section = "系统外观" }
                                MenuRow(Icons.Default.Tune, "设备动作") { section = "设备动作" }
                            }
                            Text("主页可单独关闭本次勿扰，下次进入模式时仍按这里的设置执行。",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else Group {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                when (section) {
                                    "自动开启" -> {
                                        SwitchRow("启用每周计划", scheduleEnabled) { scheduleEnabled = it }
                                        if (scheduleEnabled) {
                                            Text("重复日期", style = MaterialTheme.typography.labelLarge)
                                            DayOfWeek.entries.chunked(4).forEach { group ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    group.forEach { day ->
                                                        FilterChip(
                                                            modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                                            selected = day in days,
                                                            onClick = { days = if (day in days) days - day else days + day },
                                                            label = { Text(weekdayLabel(day)) },
                                                        )
                                                    }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                TimeButton(
                                                    label = "开始",
                                                    minute = startMinute,
                                                    onPick = { startMinute = it },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                TimeButton(
                                                    label = "结束",
                                                    minute = endMinute,
                                                    onPick = { endMinute = it },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Text(
                                                "结束时间早于或等于开始时间时，按跨午夜处理。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            OutlinedTextField(
                                                value = leadText,
                                                onValueChange = { leadText = it.filter(Char::isDigit).take(3) },
                                                label = { Text("提前开始分钟数") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        OutlinedTextField(
                                            value = priorityText,
                                            onValueChange = { priorityText = it.filter(Char::isDigit).take(4) },
                                            label = { Text("重叠优先级（0-1000）") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    "勿扰与声音" -> {
                                        SwitchRow("开启勿扰", useSystemDnd) { useSystemDnd = it }
                                        if (useSystemDnd) {
                                            Text("允许在勿扰期间发声", style = MaterialTheme.typography.labelLarge)
                                            SwitchRow("闹钟", policy.allowAlarms) { policy = policy.copy(allowAlarms = it) }
                                            SwitchRow("媒体", policy.allowMedia) { policy = policy.copy(allowMedia = it) }
                                            SwitchRow("联系人来电", policy.allowCalls) { policy = policy.copy(allowCalls = it) }
                                            SwitchRow("重复来电", policy.allowRepeatCallers) { policy = policy.copy(allowRepeatCallers = it) }
                                            SwitchRow("消息", policy.allowMessages) { policy = policy.copy(allowMessages = it) }
                                        } else {
                                            Text(
                                                "本模式不会开启勿扰，已保存的声音策略保持不变。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        SwitchRow("Android 15+ 夜间设备效果", useNightEffects) { useNightEffects = it }
                                        Text(
                                            "设备效果包括夜间模式与关闭环境显示，最终是否生效由系统和小米实现决定。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    "系统外观" -> {
                                        Text("系统深色模式", style = MaterialTheme.typography.labelLarge)
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            DarkModePolicy.entries.forEach { option ->
                                                FilterChip(
                                                    selected = darkModePolicy == option,
                                                    onClick = { darkModePolicy = option },
                                                    label = { Text(darkModeLabel(option)) },
                                                )
                                            }
                                        }
                                        Text(
                                            "开启或关闭系统深色模式需要 Shizuku 已运行并授权；选择“不修改”会保留当前系统外观。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    "设备动作" -> {
                                        Text("网络与设备动作", style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            "以下动作通过 Shizuku 固定白名单接口执行；选择“不改”不会触碰对应系统状态。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        ToggleActionRow("WLAN", deviceActions.wifi) {
                                            deviceActions = deviceActions.copy(wifi = it)
                                        }
                                        ToggleActionRow("移动数据", deviceActions.mobileData) {
                                            deviceActions = deviceActions.copy(mobileData = it)
                                        }
                                        ToggleActionRow("飞行模式", deviceActions.airplaneMode) {
                                            deviceActions = deviceActions.copy(airplaneMode = it)
                                        }
                                        ToggleActionRow("定位服务", deviceActions.location) {
                                            deviceActions = deviceActions.copy(location = it)
                                        }
                                        ToggleActionRow("蓝牙", deviceActions.bluetooth) {
                                            deviceActions = deviceActions.copy(bluetooth = it)
                                        }
                                        ToggleActionRow("NFC", deviceActions.nfc) {
                                            deviceActions = deviceActions.copy(nfc = it)
                                        }
                                        ToggleActionRow("个人热点", deviceActions.hotspot) {
                                            deviceActions = deviceActions.copy(hotspot = it)
                                        }
                                        if (hotspotEnabled && customHotspotEnabled) {
                                            OutlinedTextField(
                                                value = deviceActions.hotspotSsid,
                                                onValueChange = {
                                                    deviceActions = deviceActions.copy(hotspotSsid = it.take(32))
                                                },
                                                label = { Text("热点名称（最多 32 字节）") },
                                                isError = !hotspotSsidValid,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            OutlinedTextField(
                                                value = deviceActions.hotspotPassword,
                                                onValueChange = {
                                                    deviceActions = deviceActions.copy(hotspotPassword = it.take(63))
                                                },
                                                label = { Text("热点密码（8-63 位 ASCII）") },
                                                visualTransformation = PasswordVisualTransformation(),
                                                isError = !hotspotPasswordValid,
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Text(
                                                "热点凭据保存在本应用私有配置中，并已从系统备份规则中排除。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        } else if (hotspotEnabled) {
                                            Text(
                                                "将使用手机系统已保存的热点名称和密码。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        ToggleActionRow("省电模式", deviceActions.powerSaving) {
                                            deviceActions = deviceActions.copy(powerSaving = it)
                                        }
                                        SwitchRow("调整屏幕亮度", adjustBrightness) { adjustBrightness = it }
                                        if (adjustBrightness) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text("${brightness}%", modifier = Modifier.width(44.dp))
                                                Slider(
                                                    value = brightness.toFloat(),
                                                    onValueChange = { brightness = it.roundToInt().coerceIn(1, 100) },
                                                    valueRange = 1f..100f,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            Text(
                                                "该动作会切换到手动亮度并关闭系统自动亮度。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        SwitchRow("调整媒体音量", adjustMediaVolume) { adjustMediaVolume = it }
                                        if (adjustMediaVolume) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text("${mediaVolume}%", modifier = Modifier.width(44.dp))
                                                Slider(
                                                    value = mediaVolume.toFloat(),
                                                    onValueChange = { mediaVolume = it.roundToInt().coerceIn(MEDIA_VOLUME_RANGE) },
                                                    valueRange = 0f..100f,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                        RingerModeRow(deviceActions.ringerMode) {
                                            deviceActions = deviceActions.copy(ringerMode = it)
                                        }
                                    }
                                }
                            }
                        }
                        if (scheduleEnabled && days.isEmpty()) Text("请在自动开启中选择日期", color = MaterialTheme.colorScheme.error)
                        if (!hotspotValid) Text("请检查设备动作中的热点名称和密码", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeButton(
    label: String,
    minute: Int,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    OutlinedButton(
        onClick = {
            TimePickerDialog(
                context,
                { _, hour, valueMinute -> onPick(hour * 60 + valueMinute) },
                minute / 60,
                minute % 60,
                true,
            ).show()
        },
        modifier = modifier,
    ) {
        Icon(Icons.Default.Schedule, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(minuteLabel(minute))
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                uncheckedTrackColor = if (isSystemInDarkTheme()) Color(0xFF47474B) else Color(0xFFDBDBE0),
                uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
                checkedTrackColor = Color(0xFF28AC59), checkedThumbColor = Color.White,
            ))
    }
}

@Composable
private fun ToggleActionRow(
    label: String,
    selection: ToggleAction,
    onSelect: (ToggleAction) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToggleAction.entries.forEach { option ->
                FilterChip(
                    selected = selection == option,
                    onClick = { onSelect(option) },
                    label = { Text(toggleActionLabel(option)) },
                )
            }
        }
    }
}

@Composable
private fun RingerModeRow(
    selection: RingerModePolicy,
    onSelect: (RingerModePolicy) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("铃声模式", modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RingerModePolicy.entries.forEach { option ->
                FilterChip(
                    selected = selection == option,
                    onClick = { onSelect(option) },
                    label = { Text(ringerModeLabel(option)) },
                )
            }
        }
    }
}

private fun scheduleSummary(mode: ScenarioMode): String {
    if (!mode.scheduleEnabled || mode.schedule == null) return "仅手动切换"
    val schedule = mode.schedule
    val repeat = when (schedule.days) {
        DayOfWeek.entries.toSet() -> "每天"
        setOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
        ) -> "工作日"
        setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "周末"
        else -> "周" + schedule.days.sorted().joinToString("、") { weekdayLabel(it) }
    }
    val lead = if (schedule.leadMinutes > 0) " · 提前 ${schedule.leadMinutes} 分钟" else ""
    return "$repeat ${minuteLabel(schedule.startMinute)}-${minuteLabel(schedule.endMinute)}$lead"
}

private fun darkModeLabel(policy: DarkModePolicy): String = when (policy) {
    DarkModePolicy.UNCHANGED -> "不修改"
    DarkModePolicy.LIGHT -> "浅色"
    DarkModePolicy.DARK -> "深色"
}

private fun ScenarioSnapshot.permissionChecks() = buildList {
    add(health.notificationPolicyAccess)
    if (state.showStatusNotification) add(health.notificationsAllowed)
    add(health.exactAlarmAllowed)
    add(health.batteryUnrestricted)
}

private fun toggleActionLabel(action: ToggleAction): String = when (action) {
    ToggleAction.UNCHANGED -> "不改"
    ToggleAction.ON -> "开"
    ToggleAction.OFF -> "关"
}

private fun ringerModeLabel(mode: RingerModePolicy): String = when (mode) {
    RingerModePolicy.UNCHANGED -> "不改"
    RingerModePolicy.NORMAL -> "响铃"
    RingerModePolicy.VIBRATE -> "振动"
    RingerModePolicy.SILENT -> "静音"
}

private fun weekdayLabel(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "一"
    DayOfWeek.TUESDAY -> "二"
    DayOfWeek.WEDNESDAY -> "三"
    DayOfWeek.THURSDAY -> "四"
    DayOfWeek.FRIDAY -> "五"
    DayOfWeek.SATURDAY -> "六"
    DayOfWeek.SUNDAY -> "日"
}

private fun minuteLabel(minute: Int): String =
    "%02d:%02d".format(Locale.ROOT, minute / 60, minute % 60)

private fun dateTimeLabel(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA))

