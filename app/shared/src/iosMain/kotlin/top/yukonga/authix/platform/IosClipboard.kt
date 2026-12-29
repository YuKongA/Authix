package top.yukonga.authix.platform

import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIPasteboard
import platform.UIKit.UIPasteboardOptionExpirationDate
import platform.UIKit.UIPasteboardOptionLocalOnly
import platform.UniformTypeIdentifiers.UTTypePlainText
import top.yukonga.authix.ui.CodeClipboard

class IosClipboard : CodeClipboard {
    override fun copy(code: String) {
        val item = mapOf<Any?, Any?>(UTTypePlainText.identifier to code)
        val options = mapOf<Any?, Any?>(
            UIPasteboardOptionLocalOnly to true,
            UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(30.0),
        )
        UIPasteboard.generalPasteboard.setItems(listOf(item), options = options)
    }
}
