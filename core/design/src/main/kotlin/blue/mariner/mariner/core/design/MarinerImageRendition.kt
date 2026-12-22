package blue.mariner.mariner.core.design

/** Decode size bounds for shared remote artwork. */
enum class MarinerImageRendition(val maxPixelSize: Int) {
    Card(800),
    Backdrop(1920),
    Avatar(256)
}
