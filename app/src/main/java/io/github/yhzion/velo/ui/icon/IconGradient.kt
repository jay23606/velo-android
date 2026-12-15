package io.github.yhzion.velo.ui.icon

enum class IconGradientStyle { Linear, Radial, Mesh }

data class IconGradientStop(val colorHex: Int, val isDisplayP3: Boolean, val location: Double) {
    init {
        require(location in 0.0..1.0)
    }
}

data class IconMeshPoint(val x: Double, val y: Double, val isActive: Boolean)

/** Linear and radial sources can also have mesh points. Only [style] selects the algorithm. */
data class IconGradient(
    val stops: List<IconGradientStop>,
    val angleDegrees: Double,
    val style: IconGradientStyle,
    val centerX: Double,
    val centerY: Double,
    val scale: Double,
    val meshPoints: List<IconMeshPoint>,
    val meshBackgroundIsWhite: Boolean,
    val meshBackgroundHex: Int?,
    val meshBackgroundIsDisplayP3: Boolean,
    val primaryStopIndex: Int?,
) {
    init {
        require(stops.size >= 2 && stops.zipWithNext().all { (a, b) -> a.location <= b.location })
        require(primaryStopIndex == null || primaryStopIndex in stops.indices)
        require(style != IconGradientStyle.Mesh || stops.size == 9 && meshPoints.size == 9)
    }
}
