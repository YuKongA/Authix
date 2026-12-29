package top.yukonga.authix.storage

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.transfer.TransferFailure
import top.yukonga.authix.transfer.TransferFailure.Reason

internal suspend fun ContentResolver.writeDocument(uri: Uri, data: ByteArray, encrypted: Boolean) = withContext(Dispatchers.IO) {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw TransferFailure(Reason.LOCAL_FOLDER_REQUIRED)
    writeVerifiedDocument(data, encrypted, { openInputStream(uri) }, { mode -> openOutputStream(uri, mode) })
}
