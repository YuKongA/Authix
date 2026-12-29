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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.authix.resources.*
import top.yukonga.authix.security.DeviceUnlock
import top.yukonga.authix.transfer.TransferHost
import top.yukonga.authix.ui.*
import top.yukonga.authix.ui.security.Authorization
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults

@Composable
internal fun ExportQrScreen(page: Page, state: AuthixState, device: DeviceUnlock, host: TransferHost) {
    val qr = if (page == Page.QR) state.qr else null
    Form(stringResource(Res.string.transfer_qr_title), state::back) {
        NoticeCard(NoticeTone.WARNING, body = stringResource(Res.string.transfer_qr_warning))
        if (page != Page.QR) {
            Authorization(state, device, stringResource(Res.string.transfer_show_qr)) { access -> state.exportQr(access, host) }
        } else {
            if (qr != null) {
                LaunchedEffect(qr) {
                    delay(30_000)
                    if (state.qr === qr) state.back()
                }
            }
            val description = stringResource(Res.string.transfer_qr_description)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = Color.White),
                insideMargin = PaddingValues(16.dp),
            ) {
                if (qr != null) {
                    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).semantics { contentDescription = description }) {
                        val cell = (size.minDimension / qr.side).toInt().toFloat()
                        val margin = ((size.minDimension - cell * qr.side) / 2).toInt().toFloat()
                        for (index in qr.pixels.indices) if (qr.pixels[index]) {
                            drawRect(Color.Black, Offset(margin + index % qr.side * cell, margin + index / qr.side * cell), Size(cell, cell))
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White))
                }
            }
            NoticeCard(NoticeTone.INFO, body = stringResource(Res.string.transfer_qr_timeout))
            Primary(stringResource(Res.string.transfer_close), false, state::back)
        }
    }
}
