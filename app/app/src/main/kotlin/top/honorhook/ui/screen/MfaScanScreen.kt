package top.honorhook.ui.screen

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import top.honorhook.ui.component.Card
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 相机扫码页（2026-11-03）：CameraX ImageAnalysis 喂 zxing MultiFormatReader，命中即回调。
 * 提示条说明对准 otpauth 二维码；单帧只报一个码，连拍去重由 [delivered] 一次性收口（命中即返回不循环）。
 *
 * 回调必须回主线程（2026-12-03 真机实证）：分析线程没有 Looper，直接在分析器里写状态/弹 Toast
 * 会抛异常并被分析器自己的 catch 吞掉，调用方的列表刷新随之永不执行——表现为"扫码导入后列表
 * 要重启才出现"。同理，相机与分析线程改为跨重组持有并在 [DisposableEffect] 里清理，
 * 否则返回列表后仍在后台解码并反复回调。
 */
@Composable
fun MfaScanScreen(bottomInnerPadding: Dp = 0.dp, onBack: () -> Unit, onResult: (List<String>) -> Unit, topInset: Dp = 0.dp) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.CAMERA) }

    // 跨重组持有：分析线程/相机必须能被离开本页时清理（原来都建在 AndroidView.factory 里，
    // factory 不可逆 ⇒ 返回列表后相机与解码线程继续跑，还可能反复触发 onResult）
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember {
        MultiFormatReader().apply {
            setHints(mapOf<DecodeHintType, Any>(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
    }
    val analysis = remember {
        ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
    }
    /** 一次性收口：分析线程会连续多帧命中，只允许第一次进入导入。 */
    val delivered = remember { AtomicBoolean(false) }
    val providerRef = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysis.clearAnalyzer() }
            runCatching { providerRef.get()?.unbindAll() }
            runCatching { executor.shutdown() }
            providerRef.set(null)
        }
    }

    Column(Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInnerPadding)) {
        Card(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("对准 otpauth 二维码（其他验证器导出/网页展示均可）", fontSize = 13.sp, color = colorScheme.onSurfaceVariantSummary)
        }
        if (granted) {
            Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        analysis.setAnalyzer(executor) { proxy: ImageProxy ->
                            try {
                                if (!delivered.get()) {
                                    val uri = decodeFrame(reader, proxy)
                                    // 命中的后续动作（状态写入/Toast/列表刷新）回主线程执行：
                                    // 分析线程没有 Looper，原地调用会抛异常并被下面 catch 吞掉
                                    if (uri != null && delivered.compareAndSet(false, true)) {
                                        mainHandler.post {
                                            analysis.clearAnalyzer()
                                            onResult(listOf(uri))
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                            } finally {
                                proxy.close()
                            }
                        }
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener({
                            runCatching {
                                val provider = providerFuture.get()
                                providerRef.set(provider)
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA,
                                    Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) },
                                    analysis,
                                )
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                )
            }
        } else {
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("需要相机权限才能扫码", fontSize = 14.sp)
            }
        }
    }
}

/** 单帧解码（Y 平面转灰度 LuminanceSource）；无码返回 null。 */
private fun decodeFrame(reader: MultiFormatReader, proxy: ImageProxy): String? {
    val p = proxy.planes[0]
    val bytes = p.buffer.let { b -> val a = ByteArray(b.remaining()); b.get(a); a }
    val src = PlanarYUVLuminanceSource(
        bytes, p.rowStride, proxy.height, 0, 0, proxy.width.coerceAtMost(p.rowStride), proxy.height, false,
    )
    val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
    reader.reset()
    val text = result.text ?: return null
    return text.takeIf { it.startsWith("otpauth://") }
}
