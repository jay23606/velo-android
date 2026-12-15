package io.github.yhzion.velo.ui.icon

/** Direct ID lookup. Command resolution belongs to the core and has a different fallback. */
class ProgramIconCatalog(
    definitions: List<ProgramIconDefinition>,
    assetOnly: Map<String, ProgramIconShape> = emptyMap(),
) {
    private val byID = definitions.associateBy { it.glyphID }
    private val icons = byID.mapValues { (_, definition) -> definition.icon() }
    private val block = ProgramIconInfo(
        glyphID = "placeholder",
        label = "Block",
        isPlaceholder = true,
        shape = assetOnly["placeholder"] ?: ProgramIconShape.Placeholder("B"),
        background = iconColor(0x6B7280),
        foreground = iconColor(0xFFFFFF),
    )

    init {
        require(byID.size == definitions.size) { "Duplicate program glyph ID" }
        require(assetOnly.keys.all { it == "placeholder" && it !in byID }) { "Unexpected asset-only ID" }
    }

    val glyphIDs: Set<String> = byID.keys + assetOnly.keys

    operator fun get(glyphID: String): ProgramIconDefinition? = byID[glyphID]

    fun resolve(glyphID: String): ProgramIconInfo = icons[glyphID] ?: block
}

private fun ProgramIconDefinition.icon() = ProgramIconInfo(
    glyphID = glyphID,
    label = when (glyphID) {
        "pi", "bash", "fish", "zsh" -> glyphID
        "copilot" -> "GitHub Copilot"
        "node" -> "Node.js"
        "github" -> "GitHub CLI"
        "terminal" -> "Terminal"
        else -> title
    },
    shape = shape,
    background = iconColor(backgroundHex, backgroundIsDisplayP3),
    foreground = iconColor(foregroundHex, foregroundIsDisplayP3),
    backgroundGradient = backgroundGradient,
    foregroundGradient = foregroundGradient,
    glyphBackground = glyphBackgroundHex?.let { iconColor(it, glyphBackgroundIsDisplayP3) },
    glyphBackgroundOpacity = glyphBackgroundOpacity,
)

/** A missing process identity is Terminal. Unknown direct catalog IDs still resolve to Block. */
internal fun programIcon(glyph: String?): ProgramIconInfo =
    ProgramIconDefinitions.catalog.resolve(glyph ?: "terminal")
