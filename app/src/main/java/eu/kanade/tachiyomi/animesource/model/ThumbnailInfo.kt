package eu.kanade.tachiyomi.animesource.model

/** Seek-preview thumbnail info (Animiru-only feature; Xanyme returns null). */
data class TileInfo(
    val imageIndex: Int,
    val timeMs: Long,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

data class ThumbnailInfo(
    val tileInfo: List<TileInfo>,
    val imageTileUrls: List<String>,
)
