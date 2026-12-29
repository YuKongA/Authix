package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal suspend fun ContentResolver.readDocument(uri: Uri, limit: Int): ByteArray {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure(Reason.LOCAL_FILE_REQUIRED)
    return readBoundedDocument(limit) { openInputStream(uri) }
}
