package com.foggerz.core.model

import com.foggerz.core.common.JsonValue
import com.foggerz.core.common.asArr
import com.foggerz.core.common.asBool
import com.foggerz.core.common.asFloat
import com.foggerz.core.common.asInt
import com.foggerz.core.common.asLong
import com.foggerz.core.common.asString
import com.foggerz.core.common.get
import com.foggerz.core.common.optional
import com.foggerz.core.common.parseJson

/**
 * Serializes a [Project] document (the structural model only — no pixels) to and from
 * JSON. Pixel data for each [Cel] is stored separately as a PNG named by its surfaceId;
 * the JSON references that id. This keeps the document human-readable and the binary
 * payload out-of-band, exactly how the `.foggerz` package is laid out.
 *
 * Pure Kotlin — fully unit-testable on the JVM.
 */
object ProjectCodec {

    /** Bumped when the on-disk schema changes; [fromJson] can branch on it. */
    const val FORMAT_VERSION = 1

    // Sanity bounds for untrusted project files (a corrupt or hostile
    // .foggerz must fail cleanly, never crash or exhaust memory).
    const val MAX_SCENES = 64
    const val MAX_LAYERS_PER_SCENE = 256
    const val MAX_FRAMES = 100_000
    const val MAX_CANVAS_DIM = 8192

    fun toJsonString(project: Project, pretty: Boolean = true): String =
        encode(project).toJsonString(pretty)

    fun fromJsonString(text: String): Project = decode(parseJson(text))

    // ---- Encode --------------------------------------------------------------

    fun encode(p: Project): JsonValue = JsonValue.obj(
        "format" to JsonValue.of("foggerz-project"),
        "version" to JsonValue.of(FORMAT_VERSION),
        "id" to JsonValue.of(p.id),
        "name" to JsonValue.of(p.name),
        "canvas" to encodeCanvas(p.canvas),
        "createdAt" to JsonValue.of(p.createdAtEpochMs),
        "modifiedAt" to JsonValue.of(p.modifiedAtEpochMs),
        "activeSceneId" to (p.activeSceneId?.let { JsonValue.of(it) } ?: JsonValue.Null),
        "palette" to JsonValue.arr(p.colorPalette.map { encodeColor(it) }),
        "scenes" to JsonValue.arr(p.scenes.map { encodeScene(it) }),
    )

    private fun encodeCanvas(c: CanvasSpec): JsonValue = JsonValue.obj(
        "width" to JsonValue.of(c.widthPx),
        "height" to JsonValue.of(c.heightPx),
        "fps" to JsonValue.of(c.fps),
        "pixelAspect" to JsonValue.of(c.pixelAspect),
        "background" to encodeColor(c.backgroundColor),
    )

    private fun encodeColor(c: RgbaColor): JsonValue = JsonValue.arr(
        listOf(JsonValue.of(c.r), JsonValue.of(c.g), JsonValue.of(c.b), JsonValue.of(c.a)),
    )

    private fun encodeScene(s: Scene): JsonValue = JsonValue.obj(
        "id" to JsonValue.of(s.id),
        "name" to JsonValue.of(s.name),
        "frameCount" to JsonValue.of(s.frameCount),
        "playbackStart" to JsonValue.of(s.playbackRange.first),
        "playbackEnd" to JsonValue.of(s.playbackRange.last),
        "loop" to JsonValue.of(s.loop),
        "layers" to JsonValue.arr(s.layers.map { encodeLayer(it) }),
    )

    private fun encodeLayer(l: Layer): JsonValue = JsonValue.obj(
        "id" to JsonValue.of(l.id),
        "name" to JsonValue.of(l.name),
        "opacity" to JsonValue.of(l.opacity),
        "visible" to JsonValue.of(l.visible),
        "locked" to JsonValue.of(l.locked),
        "blendMode" to JsonValue.of(l.blendMode.name),
        "cels" to JsonValue.arr(
            l.cels.entries.sortedBy { it.key }.map { (frame, cel) ->
                encodeCel(frame, cel)
            },
        ),
    )

    private fun encodeCel(frame: Int, cel: Cel): JsonValue = JsonValue.obj(
        "frame" to JsonValue.of(frame),
        "id" to JsonValue.of(cel.id),
        "surfaceId" to JsonValue.of(cel.surfaceId),
        "transform" to JsonValue.obj(
            "tx" to JsonValue.of(cel.transform.tx),
            "ty" to JsonValue.of(cel.transform.ty),
            "scaleX" to JsonValue.of(cel.transform.scaleX),
            "scaleY" to JsonValue.of(cel.transform.scaleY),
            "rotationDeg" to JsonValue.of(cel.transform.rotationDeg),
        ),
    )

    // ---- Decode --------------------------------------------------------------

    fun decode(root: JsonValue): Project {
        val version = root.optional("version")?.asInt() ?: 1
        require(version <= FORMAT_VERSION) {
            "Project was saved by a newer version (v$version > v$FORMAT_VERSION)"
        }
        // Format check (when the field is present): refuse foreign JSON
        // that merely happens to have the right keys.
        root.optional("format")?.let { format ->
            require(format.asString() == "foggerz-project") {
                "Not a foggerz project (format='${format.asString()}')"
            }
        }
        val scenes = root["scenes"].asArr().items.map { decodeScene(it) }
        // The studio dereferences the active scene and its first layer
        // unconditionally; a file with no scenes (or a scene with no
        // layers) would crash on open. Reject it here, cleanly.
        require(scenes.isNotEmpty()) { "Project has no scenes" }
        require(scenes.size <= MAX_SCENES) { "Project has too many scenes (${scenes.size} > $MAX_SCENES)" }
        return Project(
            id = root["id"].asString(),
            name = root["name"].asString(),
            canvas = decodeCanvas(root["canvas"]),
            scenes = scenes,
            activeSceneId = root.optional("activeSceneId")?.let {
                if (it is JsonValue.Null) null else it.asString()
            } ?: scenes.firstOrNull()?.id,
            colorPalette = root.optional("palette")?.asArr()?.items?.map { decodeColor(it) }
                ?: DefaultPalette.entries,
            createdAtEpochMs = root.optional("createdAt")?.asLong() ?: System.currentTimeMillis(),
            modifiedAtEpochMs = root.optional("modifiedAt")?.asLong() ?: System.currentTimeMillis(),
        )
    }

    private fun decodeCanvas(v: JsonValue): CanvasSpec {
        val width = v["width"].asInt()
        val height = v["height"].asInt()
        val fps = v["fps"].asInt()
        // The paint engine allocates width*height pixel arrays; untrusted
        // dimensions are an allocation bomb. Bound them.
        require(width in 1..MAX_CANVAS_DIM) { "Canvas width out of range: $width" }
        require(height in 1..MAX_CANVAS_DIM) { "Canvas height out of range: $height" }
        require(fps in 1..240) { "Canvas fps out of range: $fps" }
        return CanvasSpec(
            widthPx = width,
            heightPx = height,
            fps = fps,
            pixelAspect = v.optional("pixelAspect")?.asFloat() ?: 1f,
            backgroundColor = v.optional("background")?.let { decodeColor(it) } ?: RgbaColor.WHITE,
        )
    }

    private fun decodeColor(v: JsonValue): RgbaColor {
        val a = v.asArr().items
        require(a.size >= 3) { "Color needs at least r, g, b components (got ${a.size})" }
        return RgbaColor(a[0].asFloat(), a[1].asFloat(), a[2].asFloat(), if (a.size > 3) a[3].asFloat() else 1f)
    }

    private fun decodeScene(v: JsonValue): Scene {
        val frameCount = v["frameCount"].asInt()
        require(frameCount in 1..MAX_FRAMES) { "Scene frameCount out of range: $frameCount" }
        val layers = v["layers"].asArr().items
        require(layers.isNotEmpty()) { "Scene '${v["name"].asString()}' has no layers" }
        require(layers.size <= MAX_LAYERS_PER_SCENE) {
            "Scene has too many layers (${layers.size} > $MAX_LAYERS_PER_SCENE)"
        }
        // Clamp the playback range into the scene instead of trusting it.
        val start = (v.optional("playbackStart")?.asInt() ?: 0).coerceIn(0, frameCount - 1)
        val end = (v.optional("playbackEnd")?.asInt() ?: (frameCount - 1)).coerceIn(start, frameCount - 1)
        return Scene(
            id = v["id"].asString(),
            name = v["name"].asString(),
            frameCount = frameCount,
            layers = layers.map { decodeLayer(it, frameCount) },
            playbackRange = start..end,
            loop = v.optional("loop")?.asBool() ?: true,
        )
    }

    private fun decodeLayer(v: JsonValue, frameCount: Int): Layer = Layer(
        id = v["id"].asString(),
        name = v["name"].asString(),
        opacity = v.optional("opacity")?.asFloat() ?: 1f,
        visible = v.optional("visible")?.asBool() ?: true,
        locked = v.optional("locked")?.asBool() ?: false,
        blendMode = runCatching { BlendMode.valueOf(v["blendMode"].asString()) }.getOrDefault(BlendMode.NORMAL),
        cels = v["cels"].asArr().items.associate { entry ->
            val (frame, cel) = decodeCel(entry)
            require(frame in 0 until frameCount) {
                "Cel frame $frame is outside the scene (0..${frameCount - 1})"
            }
            frame to cel
        },
    )

    private fun decodeCel(v: JsonValue): Pair<Int, Cel> {
        val frame = v["frame"].asInt()
        val t = v.optional("transform")
        val transform = if (t != null) {
            CelTransform(
                tx = t.optional("tx")?.asFloat() ?: 0f,
                ty = t.optional("ty")?.asFloat() ?: 0f,
                scaleX = t.optional("scaleX")?.asFloat() ?: 1f,
                scaleY = t.optional("scaleY")?.asFloat() ?: 1f,
                rotationDeg = t.optional("rotationDeg")?.asFloat() ?: 0f,
            )
        } else {
            CelTransform()
        }
        return frame to Cel(
            id = v["id"].asString(),
            surfaceId = v["surfaceId"].asLong(),
            transform = transform,
        )
    }
}
