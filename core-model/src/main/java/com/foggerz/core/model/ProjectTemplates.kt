package com.foggerz.core.model

/**
 * InkFrame's starter documents (Start overlay / project creator), ported
 * from inkframesv5 `NativeProjectTemplates`: the same six templates, paper
 * choices and custom-canvas bounds.
 */
data class ProjectTemplate(
    val id: String,
    val name: String,
    val description: String,
    val widthPx: Int,
    val heightPx: Int,
    val fps: Int,
    val frameCount: Int,
    val paper: ProjectPaper,
) {
    val aspectLabel: String
        get() = when {
            widthPx == heightPx -> "1:1"
            widthPx * 3 == heightPx * 4 -> "4:3"
            widthPx * 9 == heightPx * 16 -> "16:9"
            widthPx * 16 == heightPx * 9 -> "9:16"
            else -> "$widthPx:$heightPx"
        }
}

/** Named paper choices (InkFrame PAPER_PRESETS). */
enum class ProjectPaper(val displayName: String, val argb: Int) {
    BLUSH("Blush", 0xFFFFF0F3.toInt()),
    CREAM("Cream", 0xFFF5F5F0.toInt()),
    WHITE("White", 0xFFFFFFFF.toInt()),
    GRAPHITE("Graphite", 0xFF0A0A10.toInt()),
    VIOLET("Deep violet", 0xFF160018.toInt());

    val color: RgbaColor get() = RgbaColor.fromArgb(argb)

    companion object {
        /** Long-press cycle order on the Paper kid (web PAPER_PRESETS). */
        val cycle: List<ProjectPaper> = listOf(BLUSH, CREAM, GRAPHITE, VIOLET)

        fun next(currentArgb: Int): ProjectPaper {
            val i = cycle.indexOfFirst { it.argb == currentArgb }
            return cycle[(i + 1).mod(cycle.size)]
        }
    }
}

object ProjectTemplates {
    val DIMENSION_RANGE: IntRange = 256..4096
    val FPS_RANGE: IntRange = 1..24
    /** InkFrame MAX_FRAMES: the capacity badge reads "n / 120". */
    const val MAX_FRAMES: Int = 120
    val FRAME_COUNT_RANGE: IntRange = 1..MAX_FRAMES

    val classic = ProjectTemplate("classic", "Classic sketch", "Cream paper · drawing starter", 1024, 768, 12, 1, ProjectPaper.BLUSH)

    val all: List<ProjectTemplate> = listOf(
        classic,
        ProjectTemplate("hd", "HD animation", "Widescreen · 12 starter frames", 1280, 720, 12, 12, ProjectPaper.BLUSH),
        ProjectTemplate("square", "Square social", "Post, sticker, or album art", 1080, 1080, 12, 1, ProjectPaper.BLUSH),
        ProjectTemplate("phone", "Phone vertical", "Story, reel, or vertical animation", 1080, 1920, 12, 1, ProjectPaper.BLUSH),
        ProjectTemplate("pixel", "Pixel art", "Small square · 8-frame loop", 512, 512, 8, 8, ProjectPaper.CREAM),
        ProjectTemplate("neon", "Neon loop", "Dark paper · 16-frame loop", 1280, 720, 12, 16, ProjectPaper.GRAPHITE),
    )

    fun byId(id: String): ProjectTemplate? = all.firstOrNull { it.id == id }

    fun create(t: ProjectTemplate): Project =
        createProject(t.name, t.widthPx, t.heightPx, t.fps, t.frameCount, t.paper.color)

    /** A custom canvas, validated against InkFrame's tablet-safe bounds. */
    fun createCustom(name: String, widthPx: Int, heightPx: Int, fps: Int, frameCount: Int, paper: ProjectPaper): Project {
        require(widthPx in DIMENSION_RANGE) { "width must be in $DIMENSION_RANGE" }
        require(heightPx in DIMENSION_RANGE) { "height must be in $DIMENSION_RANGE" }
        require(fps in FPS_RANGE) { "fps must be in $FPS_RANGE" }
        require(frameCount in FRAME_COUNT_RANGE) { "frames must be in $FRAME_COUNT_RANGE" }
        return createProject(name.ifBlank { "Custom canvas" }, widthPx, heightPx, fps, frameCount, paper.color)
    }

    private fun createProject(name: String, w: Int, h: Int, fps: Int, frames: Int, paper: RgbaColor): Project {
        val layer = Layer(name = "Layer 1")
        val scene = Scene(name = "Scene 1", frameCount = frames, layers = listOf(layer))
        return Project(
            name = name,
            canvas = CanvasSpec(widthPx = w, heightPx = h, fps = fps, backgroundColor = paper),
            scenes = listOf(scene),
        )
    }
}
