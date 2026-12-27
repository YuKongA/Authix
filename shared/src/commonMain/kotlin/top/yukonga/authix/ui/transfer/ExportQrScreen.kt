package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.miuix.kmp.basic.TextButton

@Composable
internal fun ExportQrScreen(state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val qr = state.qr
    Form("迁移二维码", state::back) {
        Hint("此二维码包含原始密钥。任何人扫描后都能长期生成验证码，请只向自己的新设备展示。")
        if (qr == null) {
            Authorization(state, device) { password, key -> state.exportQr(password, key, host) }
        } else {
            LaunchedEffect(qr) { delay(30_000); state.back() }
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).semantics { contentDescription = "账户迁移二维码" }) {
                val cell = (size.minDimension / qr.side).toInt().toFloat()
                val margin = ((size.minDimension - cell * qr.side) / 2).toInt().toFloat()
                for (index in qr.pixels.indices) if (qr.pixels[index]) {
                    drawRect(Color.Black, Offset(margin + index % qr.side * cell, margin + index / qr.side * cell), Size(cell, cell))
                }
            }
            Hint("30 秒后自动关闭，离开应用会立即隐藏。")
            Primary("关闭", false, state::back)
        }
    }
}

@Composable
internal fun Authorization(state: AuthixState, device: DeviceUnlock, authorize: (String, DeviceUnlock?) -> Unit) {
    val password = remember { TextFieldState() }
    SecretField("主密码", password, !state.busy)
    ErrorText(state.error)
    Primary("验证身份", state.busy) {
        if (password.text.isEmpty()) state.error = "请输入主密码。" else authorize(password.text.toString(), null)
    }
    if (state.quick) TextButton("使用指纹或锁屏密码", { authorize("", device) }, Modifier.fillMaxWidth(), enabled = !state.busy)
}
