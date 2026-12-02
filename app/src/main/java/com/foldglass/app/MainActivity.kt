package com.foldglass.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Скрываем системные панели для полного погружения
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                FoldGlassScreen()
            }
        }
    }
}

@Composable
fun FoldGlassScreen() {
    val context = LocalContext.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Датчик угла шарнира (TYPE_HINGE_ANGLE)
    var liveHingeAngle by remember { mutableFloatStateOf(180f) }
    var hasHingeSensor by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val hingeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
        hasHingeSensor = hingeSensor != null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_HINGE_ANGLE) {
                    liveHingeAngle = event.values[0].coerceIn(0f, 180f)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        if (hingeSensor != null) {
            sensorManager.registerListener(listener, hingeSensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose { sensorManager.unregisterListener(listener) }
    }

    // Настройки эффекта
    var useManualSlider by remember { mutableStateOf(false) }
    var manualAngle by remember { mutableFloatStateOf(180f) }
    var transparentOnFold by remember { mutableStateOf(true) }
    var startAngle by remember { mutableFloatStateOf(170f) }
    var endAngle by remember { mutableFloatStateOf(70f) }
    var showSettings by remember { mutableStateOf(false) }

    val activeAngle = if (useManualSlider || !hasHingeSensor) manualAngle else liveHingeAngle

    // Расчёт прозрачности (0f = полностью прозрачный, 1f = обычный экран)
    val targetAlpha = remember(activeAngle, startAngle, endAngle, transparentOnFold) {
        val range = (startAngle - endAngle).coerceAtLeast(10f)
        val normalized = ((activeAngle - endAngle) / range).coerceIn(0f, 1f)
        if (transparentOnFold) normalized else 1f - normalized
    }

    val smoothAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "alpha"
    )

    // Текущее время
    var timeText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
        while (true) {
            val now = Date()
            timeText = timeFmt.format(now)
            dateText = dateFmt.format(now)
            delay(1000)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {

        // 1. Задний слой: живая картинка с основной камеры
        if (hasCameraPermission) {
            CameraPreviewLayer(modifier = Modifier.fillMaxSize())
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Разрешить доступ к камере")
                }
            }
        }

        // 2. Передний слой: минималистичный интерфейс, который растворяется при сгибе
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(smoothAlpha)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0B0E14),
                            Color(0xFF141923),
                            Color(0xFF0A0C10)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = timeText,
                    color = Color.White,
                    fontSize = 84.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-2).sp
                )
                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 18.sp
                )
            }
        }

        // 3. Эффект стеклянного блика по линии сгиба при складывании
        val glassIntensity = (1f - smoothAlpha).coerceIn(0f, 1f)
        if (glassIntensity > 0.05f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.35f * glassIntensity),
                                Color.Transparent,
                                Color.White.copy(alpha = 0.25f * glassIntensity)
                            )
                        ),
                        shape = RoundedCornerShape(16.dp)
                    )
            )
            // Вертикальный блик по центру сгиба
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(48.dp)
                    .align(Alignment.Center)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.16f * glassIntensity),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // 4. Незаметная кнопка настроек и индикатор угла внизу
        if (!showSettings) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    .clickable { showSettings = true }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${activeAngle.toInt()}°",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "• Настройки",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 14.sp
                )
            }
        }

        // 5. Панель настроек
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xEE14171F))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Настройки FoldGlass", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showSettings = false }) {
                        Text("Закрыть", color = Color(0xFF7CA7FF))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Прозрачность при сгибе", color = Color.White, fontSize = 14.sp)
                    Switch(checked = transparentOnFold, onCheckedChange = { transparentOnFold = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (hasHingeSensor) "Ручной тест (вместо датчика)" else "Датчик не найден (тест)",
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Switch(checked = useManualSlider, onCheckedChange = { useManualSlider = it })
                }

                if (useManualSlider || !hasHingeSensor) {
                    Text("Тест угла: ${manualAngle.toInt()}°", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    Slider(value = manualAngle, onValueChange = { manualAngle = it }, valueRange = 0f..180f)
                }

                Text("Начало эффекта: ${startAngle.toInt()}°", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Slider(value = startAngle, onValueChange = { startAngle = it }, valueRange = 90f..180f)

                Text("Макс. прозрачность: ${endAngle.toInt()}°", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Slider(value = endAngle, onValueChange = { endAngle = it }, valueRange = 10f..150f)
            }
        }
    }
}

@Composable
fun CameraPreviewLayer(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview
                    )
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}
