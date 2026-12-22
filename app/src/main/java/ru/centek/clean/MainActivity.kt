package ru.centek.clean

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.HttpURLConnection
import java.util.Locale
import kotlin.concurrent.thread

private val Bg = Color(0xFF0B1020)
private val Panel = Color(0xFF151E32)
private val Accent = Color(0xFF65D6C4)
private val Muted = Color(0xFF9BAAC2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(
            primary = Accent, background = Bg, surface = Panel,
            onBackground = Color.White, onSurface = Color.White
        )) { CentekCleanApp() } }
    }
}

@Composable
private fun CentekCleanApp() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("home") }
    var status by remember { mutableStateOf("Ожидание") }
    var devices by remember { mutableStateOf(listOf<FoundDevice>()) }
    var selected by remember { mutableStateOf<FoundDevice?>(null) }
    var remoteData by remember { mutableStateOf<JSONObject?>(null) }

    DisposableEffect(mode) {
        if (mode == "tv") TvAgent.start(context) { status = it }
        onDispose { if (mode == "tv") TvAgent.stop(); if (mode == "phone") NsdDiscovery.stop() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
        when (mode) {
            "tv" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Header("CENTEK CLEAN", "Режим телевизора")
                Text("Телевизор доступен для управления в локальной Wi-Fi сети.", color = Muted)
                InfoCard("Состояние подключения", status)
                TvStats()
                InstalledAppsPanel()
                Button(onClick = { context.startActivity(Intent("android.settings.INTERNAL_STORAGE_SETTINGS")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Storage, null); Spacer(Modifier.width(8.dp)); Text("Открыть настройки хранилища")
                }
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Системные настройки")
                }
                Spacer(Modifier.weight(1f))
                Text("Для возврата нажмите «Назад».", color = Muted)
            }
            "phone" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Header("CENTEK CLEAN", "Управление с телефона")
                Text("Поиск телевизоров в этой Wi-Fi сети", color = Muted)
                Button(onClick = {
                    devices = emptyList()
                    remoteData = null
                    status = "Поиск устройств…"
                    NsdDiscovery.scan(context, onFound = { found ->
                        devices = (devices.filterNot { it.host == found.host && it.port == found.port } + found)
                        status = "Найдено телевизоров: ${devices.size}"
                    }, onError = { status = it }, onFinished = {
                        status = if (devices.isEmpty()) {
                            "Поиск завершён: телевизоры не найдены. Запустите CENTEK CLEAN на ТВ и подключите оба устройства к одной Wi-Fi сети."
                        } else {
                            "Поиск завершён. Найдено телевизоров: ${devices.size}"
                        }
                    })
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Найти телевизоры")
                }
                InfoCard("Статус", status)
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(devices) { device ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                selected = device
                                status = "Получение данных…"
                                thread {
                                    val data = fetchStatus(device.host, device.port)
                                    (context as? ComponentActivity)?.runOnUiThread {
                                        remoteData = data
                                        status = if (data != null) "Подключено: ${device.name}" else "Не удалось получить ответ от ТВ"
                                    }
                                }
                            }) {
                            Column(Modifier.padding(14.dp)) {
                                Text(device.name, fontWeight = FontWeight.SemiBold)
                                Text("${device.host}:${device.port}", color = Muted)
                            }
                        }
                    }
                }
                remoteData?.let { data ->
                    InfoCard("Свободная память ТВ", "${data.optString("ramFree", "—")} из ${data.optString("ramTotal", "—")}")
                    InfoCard("Внутреннее хранилище", "${data.optString("storageFree", "—")} свободно из ${data.optString("storageTotal", "—")}")
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { mode = "home" }, modifier = Modifier.fillMaxWidth()) { Text("На главный экран") }
            }
            else -> Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Spacer(Modifier.height(20.dp))
                Header("CENTEK CLEAN", "Очистка и контроль телевизора")
                Text("Выберите, где запустить приложение.", color = Muted)
                ModeCard("Телевизор", "Анализ памяти и подключение к телефону", Icons.Default.Tv) { mode = "tv" }
                ModeCard("Телефон", "Поиск и мониторинг телевизоров по Wi-Fi", Icons.Default.Devices) { mode = "phone" }
                Spacer(Modifier.weight(1f))
                Text("Без root • Безопасные системные действия • Локальная сеть", color = Muted)
                Text("Версия 1.0.0", color = Muted)
            }
        }
    }
}

@Composable
private fun Header(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Accent)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

@Composable
private fun ModeCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(14.dp))
            Column { Text(title, fontWeight = FontWeight.Bold); Text(subtitle, color = Muted) }
        }
    }
}

@Composable
private fun InfoCard(title: String, value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, color = Muted, style = MaterialTheme.typography.labelMedium)
            Text(value, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TvStats() {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    val stats = remember(refreshKey) { readLocalStats(context) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Диагностика устройства", fontWeight = FontWeight.Bold)
            IconButton(onClick = { refreshKey++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить показатели", tint = Accent)
            }
        }
        InfoCard("Свободная оперативная память", stats.first)
        InfoCard("Всего оперативной памяти", stats.second)
        InfoCard("Свободное внутреннее хранилище", stats.third)
        InfoCard("Общий объём хранилища", stats.fourth)
        Text(
            "Показатели обновляются по нажатию кнопки. Освобождение места выполняйте через системные настройки: Android TV не разрешает обычным приложениям удалять кэш других программ.",
            color = Muted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private data class InstalledApp(val label: String, val packageName: String)
private data class AppStorageInfo(val total: String, val app: String, val data: String, val cache: String)

private fun hasUsageAccess(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    return try {
        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) { false }
}

private fun readAppStorage(context: Context, packageName: String): AppStorageInfo? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !hasUsageAccess(context)) return null
    return try {
        val storageStats = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val stats = storageStats.queryStatsForPackage(StorageManager.UUID_DEFAULT, packageName, Process.myUserHandle())
        AppStorageInfo(
            total = formatBytes(stats.appBytes + stats.dataBytes + stats.cacheBytes),
            app = formatBytes(stats.appBytes),
            data = formatBytes(stats.dataBytes),
            cache = formatBytes(stats.cacheBytes)
        )
    } catch (_: Exception) { null }
}

@Composable
private fun InstalledAppsPanel() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var usageAllowed by remember { mutableStateOf(hasUsageAccess(context)) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var appSizes by remember { mutableStateOf<Map<String, AppStorageInfo>>(emptyMap()) }
    var loadingSizes by remember { mutableStateOf(false) }
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { resolve ->
                val packageName = resolve.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == context.packageName) return@mapNotNull null
                InstalledApp(resolve.loadLabel(context.packageManager)?.toString() ?: packageName, packageName)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                usageAllowed = hasUsageAccess(context)
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshKey, usageAllowed) {
        if (usageAllowed) {
            loadingSizes = true
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val map = LinkedHashMap<String, AppStorageInfo>()
                apps.forEach { app ->
                    readAppStorage(context, app.packageName)?.let { map[app.packageName] = it }
                }
                map
            }
            appSizes = result
            loadingSizes = false
        } else {
            appSizes = emptyMap()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Установленные приложения", fontWeight = FontWeight.Bold)
            IconButton(onClick = { refreshKey++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить список", tint = Accent)
            }
        }
        Text("Размеры приложений доступны после отдельного разрешения Android.", color = Muted, style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !usageAllowed) {
            Button(
                onClick = {
                    try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    catch (_: Exception) { try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {} }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Разрешить просмотр размера приложений") }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            InfoCard("Размеры приложений", "Эта версия Android не предоставляет нужный системный API.")
        }
        if (loadingSizes) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text("Считываем размеры приложений…", color = Muted)
        }
        if (apps.isEmpty()) {
            InfoCard("Список приложений", "Не удалось получить список запускаемых приложений.")
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(apps) { app ->
                    val size = appSizes[app.packageName]
                    Card(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                            try { context.startActivity(intent) } catch (_: Exception) {}
                        },
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(app.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(size?.total ?: if (usageAllowed) "Недоступно" else "—", color = Accent, fontWeight = FontWeight.SemiBold)
                            }
                            Text(app.packageName, color = Muted, style = MaterialTheme.typography.bodySmall)
                            if (size != null) {
                                Text("Приложение: ${size.app} • Данные: ${size.data} • Кэш: ${size.cache}", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Открыть настройки приложения", color = Accent, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Text("CENTEK CLEAN показывает статистику и открывает штатные настройки. Очистка кэша и данных выполняется только самим пользователем в Android.", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

private data class FoundDevice(val name: String, val host: String, val port: Int)

private object NsdDiscovery {
    private const val TYPE = "_centekclean._tcp."
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var activeManager: NsdManager? = null
    @Volatile private var activeListener: NsdManager.DiscoveryListener? = null
    @Volatile private var multicastLock: WifiManager.MulticastLock? = null
    private var finishCallback: (() -> Unit)? = null

    fun scan(
        context: Context,
        onFound: (FoundDevice) -> Unit,
        onError: (String) -> Unit,
        onFinished: () -> Unit
    ) {
        stop()
        val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        activeManager = manager
        finishCallback = onFinished
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("CENTEK_CLEAN_discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            multicastLock = null
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains("centekclean", ignoreCase = true)) {
                    try {
                        manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                onFound(FoundDevice(info.serviceName, host, info.port))
                            }
                        })
                    } catch (_: Exception) {}
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) { releaseLock() }
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onError("Не удалось начать поиск (код $errorCode)")
                try { manager.stopServiceDiscovery(this) } catch (_: Exception) {}
                finish()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                releaseLock()
            }
        }
        activeListener = listener
        try {
            manager.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            handler.postDelayed({ stop(); finish() }, 10000)
        } catch (_: Exception) {
            onError("Поиск устройств недоступен на этой версии системы")
            finish()
        }
    }

    private fun finish() {
        val callback = finishCallback
        finishCallback = null
        callback?.invoke()
    }

    private fun releaseLock() {
        try {
            multicastLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {}
        multicastLock = null
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        val manager = activeManager
        val listener = activeListener
        if (manager != null && listener != null) {
            try { manager.stopServiceDiscovery(listener) } catch (_: Exception) {}
        }
        activeManager = null
        activeListener = null
        releaseLock()
    }
}

private object TvAgent {
    @Volatile private var running = false
    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null

    fun start(context: Context, report: (String) -> Unit) {
        if (running) return
        running = true
        thread {
            try {
                val socket = ServerSocket(0)
                server = socket
                nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
                val info = NsdServiceInfo().apply {
                    serviceName = "CENTEK-CLEAN-TV"
                    serviceType = "_centekclean._tcp."
                    port = socket.localPort
                }
                val listener = object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(serviceInfo: NsdServiceInfo) { report("Доступен в сети: ${serviceInfo.serviceName}") }
                    override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { report("Ошибка регистрации в сети: $errorCode") }
                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                    override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                }
                registration = listener
                nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
                report("Ожидание подключения телефона…")
                while (running) {
                    val client = socket.accept()
                    thread { serve(client, context) }
                }
            } catch (e: Exception) {
                if (running) report("Сервер недоступен: ${e.message ?: "ошибка"}")
            }
        }
    }

    private fun serve(client: Socket, context: Context) {
        client.use { s ->
            try {
                val input = s.getInputStream()
                var previous = -1
                var current: Int
                while (true) {
                    current = input.read()
                    if (current == -1 || (previous == 13 && current == 10)) break
                    previous = current
                }
                val data = readLocalStats(context)
                val json = JSONObject().put("ramFree", data.first).put("ramTotal", data.second)
                    .put("storageFree", data.third).put("storageTotal", data.fourth).toString()
                val bytes = json.toByteArray(Charsets.UTF_8)
                val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                s.getOutputStream().write(header.toByteArray(Charsets.UTF_8))
                s.getOutputStream().write(bytes)
            } catch (_: Exception) {}
        }
    }

    fun stop() {
        running = false
        try { registration?.let { nsd?.unregisterService(it) } } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        registration = null
        server = null
    }
}

private data class LocalStats(val first: String, val second: String, val third: String, val fourth: String)

private fun readLocalStats(context: Context): LocalStats {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(memory)
    val stat = StatFs(Environment.getDataDirectory().path)
    val free = stat.availableBytes
    val total = stat.totalBytes
    return LocalStats(formatBytes(memory.availMem), formatBytes(memory.totalMem), formatBytes(free), formatBytes(total))
}

private fun formatBytes(bytes: Long): String {
    val units = arrayOf("Б", "КБ", "МБ", "ГБ", "ТБ")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[index])
}

private fun fetchStatus(host: String, port: Int): JSONObject? {
    return try {
        val connection = (URL("http://$host:$port/").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            requestMethod = "GET"
        }
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        JSONObject(text)
    } catch (_: Exception) { null }
}
