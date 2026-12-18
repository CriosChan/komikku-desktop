package tachiyomi.decoder

/** Same API as tachiyomi's image-decoder (shadowed together with [ImageDecoder]). */
data class ImageType(val format: Format, val isAnimated: Boolean) {
    constructor(format: Int, isAnimated: Boolean) : this(Format.from(format), isAnimated)
}

enum class Format {
    Jpeg,
    Png,
    Webp,
    Gif,
    Heif,
    Avif,
    Jxl,
    ;

    companion object {
        fun from(value: Int): Format = entries[value]
    }
}
