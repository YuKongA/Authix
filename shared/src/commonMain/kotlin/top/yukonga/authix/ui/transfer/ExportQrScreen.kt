package top.yukonga.authix.ui.transfer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import top.yukonga.authix.ui.security.Authorization

@Composable
internal fun ExportQrScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val qr = if (page == Page.QR) state.qr ?: return else null
    Form("迁移二维码", state::back) {
        Hint("此二维码包含原始密钥。任何人扫描后都能长期生成验证码，请只向自己的新设备展示。")
        if (qr == null) {
            Authorization(state, device, "显示二维码") { access -> state.exportQr(access, host) }
        } else {
            LaunchedEffect(qr) {
                delay(30_000)
                if (state.qr === qr) state.back()
            }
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
