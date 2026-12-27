package com.nuvio.app.nawflix.disk

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun digest(bytes: ByteArray): String =
    java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

@Serializable
internal data class CinemaIndex(
    val library: DiskIndex,
    val captions: Map<String, List<String>>
)

internal data class SharedRoot(val id: String, val directory: File, val index: DiskIndex)

internal data class SharedAsset(val folder: String, val root: Path, val path: Path) {
    // Re-check the actual file on every open, including after a junction is replaced.
    fun resolve(): Path? = runCatching {
        val real = path.toRealPath()
        real.takeIf { it.startsWith(root) && it == path && Files.isRegularFile(it) }
    }.getOrNull()
}

internal class SharedCinema private constructor(
    val assets: Map<String, SharedAsset>,
    val bytes: ByteArray,
    val count: Int,
    val revision: String = UUID.randomUUID().toString()
) {
    companion object {
        val empty = build(emptyList())
        fun build(roots: List<SharedRoot>): SharedCinema {
            val files = mutableListOf<DiskFile>()
            val titles = mutableMapOf<String, DiskTitle>()
            val separate = mutableSetOf<String>()
            val assets = mutableMapOf<String, SharedAsset>()
            val captions = mutableMapOf<String, List<String>>()
            val directories = mutableMapOf<File, List<File>>()
            for ((id, directory, index) in roots) {
                val root = runCatching { directory.toPath().toRealPath() }.getOrNull() ?: continue
                if (root.parent == null || root != directory.toPath().toAbsolutePath().normalize()) continue
                for (file in index.files) {
                    if (!DiskNames.isVideo(file.path)) continue
                    val path = root.resolve(file.path).normalize()
                    if (!path.startsWith(root) || path.fileName.toString() != file.name) continue
                    val asset = SharedAsset(id, root, path)
                    if (asset.resolve() == null) continue
                    val key = digest("$id|${file.path}".toByteArray())
                    val copy = file.copy(path = "$key/${file.name}")
                    files += copy
                    assets[key] = asset
                    val title = index.titles[index.keyOf(file)]
                    val split = file.path in index.separate || (titles[copy.group] != null && titles[copy.group] != title)
                    if (split) separate.add(copy.path)
                    if (title != null) titles[if (split) "file|${copy.path}" else copy.group] = title
                    val base = path.toFile().nameWithoutExtension
                    val tracks = directories.getOrPut(path.parent.toFile()) {
                        path.parent.toFile().listFiles().orEmpty().filter {
                            it.extension.lowercase() in setOf("srt","vtt","ass","ssa")
                        }
                    }.filter { it.name.startsWith("$base.", true) && it.length() <= 8_388_608 }
                        .mapNotNull { sub ->
                            val track = SharedAsset(id, root, sub.toPath())
                            if (track.resolve() == null) return@mapNotNull null
                            val subId = digest("$key|${sub.name}".toByteArray())
                            assets[subId] = track
                            "$subId/${sub.name}"
                        }
                    if (tracks.isNotEmpty()) captions[key] = tracks
                }
            }
            val model = CinemaIndex(DiskIndex(files = files, titles = titles, separate = separate), captions)
            return SharedCinema(assets, Json.encodeToString(model).toByteArray(), files.size)
        }
    }
}

internal fun byteSlice(header: String?, length: Long): LongRange? {
    if (header == null) return 0L until length
    if (length <= 0) return null
    val match = Regex("bytes=([0-9]*)-([0-9]*)").matchEntire(header.trim()) ?: return null
    val (left, right) = match.destructured
    if (left.isEmpty()) {
        val tail = right.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return (length - tail.coerceAtMost(length)) until length
    }
    val start = left.toLongOrNull() ?: return null
    val end = if (right.isEmpty()) length - 1 else right.toLongOrNull() ?: return null
    return (start..minOf(end, length - 1)).takeUnless { it.isEmpty() }
}
