package dev.peachycad.lumositty

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.flutter.embedding.android.FlutterActivity

class RemoteActivity : FlutterActivity() {
    override fun getDartEntrypointFunctionName() = "mainRemote"
    override fun getInitialRoute() = intent.getStringExtra("address")
}

class JoinActivity : ComponentActivity() {
    private var address by mutableStateOf("")
    private var issue by mutableStateOf("")
    private val cameraError = "Нет доступа к камере. Введите адрес вручную."
    private val scanner = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (raw == null) issue = "Сканирование прервано. Введите адрес вручную."
        else connect(raw)
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) scan() else issue = cameraError
    }

    private fun scan() {
        when {
            !packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> issue = cameraError
            checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ->
                permission.launch(Manifest.permission.CAMERA)
            else -> scanner.launch(
                ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setOrientationLocked(false)
                    .setPrompt("Наведите камеру на QR с ТВ. Назад — ввести вручную.")
                    .setBeepEnabled(false)
            )
        }
    }

    private fun connect(raw: String) {
        val url = normalizeAddress(raw)
        if (url == null) {
            issue = if ('#' !in raw && raw.isNotBlank()) {
                "Не хватает кода после #. Сверьте адрес с экраном ТВ."
            } else {
                "Проверьте локальный адрес ТВ, порт 8787 и код из 8 цифр."
            }
            return
        }
        issue = ""
        address = url.removePrefix("http://")
        getPreferences(MODE_PRIVATE).edit { putString("address", address) }
        startActivity(Intent(this, RemoteActivity::class.java).putExtra("address", url))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        address = savedInstanceState?.getString("draft") ?: getPreferences(MODE_PRIVATE)
            .getString("address", "").orEmpty().removePrefix("http://")
        issue = savedInstanceState?.getString("issue").orEmpty()
        setContent {
            JoinScreen(
                address = address,
                issue = issue,
                onChange = { address = it; issue = "" },
                onScan = ::scan,
                onConnect = { connect(address) }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft", address)
        outState.putString("issue", issue)
        super.onSaveInstanceState(outState)
    }
}

private val ink = Color(0xfff6f6f6)
private val bg = Color(0xff0d0d0d)
private val panel = Color(0xff202020)
private val dim = Color(0xffb8b8b8)

@Composable
private fun JoinScreen(
    address: String,
    issue: String,
    onChange: (String) -> Unit,
    onScan: () -> Unit,
    onConnect: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val submit = { focus.clearFocus(); onConnect() }
    val shape = RoundedCornerShape(9.dp)
    val control = Modifier.fillMaxWidth().heightIn(min = 62.dp)
    val primary = ButtonDefaults.buttonColors(containerColor = ink, contentColor = bg)
    val secondary = ButtonDefaults.buttonColors(containerColor = panel, contentColor = ink)
    val manual = address.isNotBlank() || issue.isNotEmpty()
    MaterialTheme(colorScheme = darkColorScheme(
        primary = ink, onPrimary = bg, surface = bg, onSurface = ink, error = ink
    )) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 500.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(24.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(28.dp)) {
                            listOf(15, 28, 20, 11).forEachIndexed { i, h ->
                                val x = (i * 7 + 2).dp.toPx()
                                val half = h.dp.toPx() / 2 - 2.dp.toPx()
                                drawLine(ink, Offset(x, center.y - half), Offset(x, center.y + half),
                                    4.dp.toPx(), StrokeCap.Round)
                            }
                        }
                        Text(" Lumositty", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(50.dp))
                    Text("Подключить ТВ", fontSize = 36.sp, lineHeight = 44.sp,
                        letterSpacing = (-1).sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(15.dp))
                    Text("Телефон и ТВ должны быть в одной сети Wi-Fi.",
                        color = dim, fontSize = 19.sp, lineHeight = 24.sp)
                    Spacer(Modifier.height(44.dp))
                    Button(
                        onClick = { focus.clearFocus(); onScan() },
                        modifier = control, shape = shape, colors = if (manual) secondary else primary
                    ) { Text("Сканировать QR", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.height(54.dp))
                    Text("Адрес с экрана ТВ", fontSize = 19.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(13.dp))
                    OutlinedTextField(
                        value = address,
                        onValueChange = onChange,
                        modifier = control.semantics { contentDescription = "Адрес с экрана ТВ" },
                        singleLine = true,
                        placeholder = { Text("IP, порт и код после #", color = dim) },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 17.sp),
                        shape = shape,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = panel, unfocusedContainerColor = panel,
                            focusedBorderColor = ink, unfocusedBorderColor = Color(0xff626262)
                        ),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        issue.ifEmpty { "Введите адрес целиком, включая код после знака #." },
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (issue.isEmpty()) dim else ink, lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(72.dp))
                    Button(
                        onClick = submit, modifier = control,
                        shape = shape, colors = if (manual) primary else secondary
                    ) { Text("Подключиться", fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
