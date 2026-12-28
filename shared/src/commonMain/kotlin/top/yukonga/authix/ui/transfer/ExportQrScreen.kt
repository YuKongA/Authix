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
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ExportQrScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val qr = if (page == Page.QR) state.qr ?: return else null
    Form(stringResource(Res.string.transfer_qr_title), state::back) {
        Text(stringResource(Res.string.transfer_qr_warning))
        if (qr == null) {
            Authorization(state, device, stringResource(Res.string.transfer_show_qr)) { access -> state.exportQr(access, host) }
        } else {
            LaunchedEffect(qr) {
                delay(30_000)
                if (state.qr === qr) state.back()
            }
            Hint(stringResource(Res.string.transfer_qr_timeout))
            val description = stringResource(Res.string.transfer_qr_description)
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).semantics { contentDescription = description }) {
                val cell = (size.minDimension / qr.side).toInt().toFloat()
                val margin = ((size.minDimension - cell * qr.side) / 2).toInt().toFloat()
                for (index in qr.pixels.indices) if (qr.pixels[index]) {
                    drawRect(Color.Black, Offset(margin + index % qr.side * cell, margin + index / qr.side * cell), Size(cell, cell))
                }
            }
            Primary(stringResource(Res.string.transfer_close), false, state::back)
        }
    }
}
