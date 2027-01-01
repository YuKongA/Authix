package top.yukonga.authix.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.authix.icons.IconPack
import top.yukonga.authix.icons.decodeIconBitmap
import top.yukonga.authix.icons.findIcon
import top.yukonga.authix.otp.Otp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private data class BadgeTone(
    val lightBackground: Color,
    val lightForeground: Color,
    val darkBackground: Color,
    val darkForeground: Color,
)

private val BadgePalette = listOf(
    BadgeTone(Color(0xFFE7F0FF), Color(0xFF1A5FD0), Color(0xFF172742), Color(0xFF7BB4FF)),
    BadgeTone(Color(0xFFECEBFF), Color(0xFF4B42D1), Color(0xFF211E45), Color(0xFFA7A2FF)),
    BadgeTone(Color(0xFFF3EBFF), Color(0xFF7335CC), Color(0xFF2A1B42), Color(0xFFC8A0FF)),
    BadgeTone(Color(0xFFFFEBF4), Color(0xFFB8246D), Color(0xFF3E182B), Color(0xFFFF8EC4)),
    BadgeTone(Color(0xFFFFECEA), Color(0xFFC4302B), Color(0xFF411B19), Color(0xFFFF8E85)),
    BadgeTone(Color(0xFFFFF1E3), Color(0xFFB8540A), Color(0xFF3E2613), Color(0xFFFFB26B)),
    BadgeTone(Color(0xFFE6F6EC), Color(0xFF147542), Color(0xFF153323), Color(0xFF68D89B)),
    BadgeTone(Color(0xFFE5F6F5), Color(0xFF0D736B), Color(0xFF133330), Color(0xFF5ED6C9)),
)

private object IconBitmapCache {
    private const val MAX_ENTRIES = 256
    private val map = LinkedHashMap<String, ImageBitmap>()

    fun get(key: String): ImageBitmap? {
        val hit = map.remove(key) ?: return null
        map[key] = hit
        return hit
    }

    fun put(key: String, bitmap: ImageBitmap) {
        map.remove(key)
        map[key] = bitmap
        while (map.size > MAX_ENTRIES) {
            val eldest = map.keys.firstOrNull() ?: break
            map.remove(eldest)
        }
    }
}

@Composable
internal fun AccountIcon(
    otp: Otp,
    iconPacks: List<IconPack>,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val cornerRadius = size * (24f / 88f)
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx().roundToInt().coerceAtLeast(32) }
    val matched = remember(iconPacks, otp.issuer, otp.name) { iconPacks.findIcon(otp) }
    val cacheKey = if (matched != null) {
        "${matched.pack.metadata.uuid}:${matched.pack.metadata.version}:${matched.asset.filename}:${matched.asset.contentHash}:$sizePx"
    } else {
        null
    }

    val bitmap by produceState<ImageBitmap?>(
        initialValue = cacheKey?.let(IconBitmapCache::get),
        key1 = cacheKey,
    ) {
        val key = cacheKey ?: run {
            value = null
            return@produceState
        }
        IconBitmapCache.get(key)?.let {
            value = it
            return@produceState
        }
        val target = matched?.asset ?: return@produceState
        val decoded = withContext(Dispatchers.Default) {
            decodeIconBitmap(target.bytes, target.isSvg, sizePx)
        }
        if (decoded != null) {
            IconBitmapCache.put(key, decoded)
            value = decoded
        } else {
            value = null
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = null,
            modifier = modifier
                .size(size)
                .squircleClip(cornerRadius),
            contentScale = ContentScale.Fit,
        )
    } else {
        MonogramBadge(
            label = otp.issuer.ifBlank { otp.name },
            size = size,
            cornerRadius = cornerRadius,
            modifier = modifier,
        )
    }
}

@Composable
private fun MonogramBadge(
    label: String,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val trimmed = label.trim()
    val initial = remember(trimmed) {
        trimmed.firstOrNull { !it.isWhitespace() }?.uppercaseChar()?.toString() ?: "?"
    }
    val tone = remember(trimmed) {
        val key = trimmed.lowercase()
        var hash = 2166136261u
        for (ch in key) {
            hash = (hash xor ch.code.toUInt()) * 16777619u
        }
        BadgePalette[(hash % BadgePalette.size.toUInt()).toInt()]
    }
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val background = if (isDark) tone.darkBackground else tone.lightBackground
    val foreground = if (isDark) tone.darkForeground else tone.lightForeground
    val fontSize = (size.value * 0.44f).sp

    Box(
        modifier = modifier
            .size(size)
            .squircleClip(cornerRadius)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = foreground,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
