package com.roploop.app.core

/** عائلة الفرشاة: تحدد كيف تُرسم الضربة (حبر، رصاص، ماء، بخاخ...). */
enum class BrushKind {
    PEN, PENCIL, MARKER, AIRBRUSH, WATERCOLOR, SPRAY, SPATTER, CHARCOAL, PASTEL,
    CALLIGRAPHY, DOTTED, WIRE, FILL, GRAIN, CROSSHATCH, HALFTONE, PATTERN, WALL
}

/**
 * تعريف فرشاة واحدة. فرش Concepts مستوحاة هنا بأسلوب إجرائي مستقل
 * (بلا أي أصول أو ملفات من التطبيق الأصلي).
 */
data class Brush(
    val id: String,
    val name: String,
    val pack: String,
    val kind: BrushKind,
    val widthFactor: Float = 1f,
    val opacity: Float = 1f,
    val pressure: Float = 1f,
    val spacing: Float = 0.15f,
    val variant: Int = 0,
    val grain: Float = 0f
)

data class BrushPack(val id: String, val name: String, val description: String, val brushes: List<Brush>)

/**
 * مكتبة الفرش: 14 حزمة رسم و182 فرشاة (مقابل 15 حزمة في Concepts: الثلاث عشرة
 * الأولى فرش مرسومة، وDemo Pack تجريبي، وحزمة الأدوات تنفَّذ كأدوات في الواجهة).
 * كل الحزم مجانية بالكامل.
 */
object BrushLibrary {

    const val DEFAULT_ID = "basics.pen"

    private val VARIANT_KINDS = setOf(
        BrushKind.WATERCOLOR, BrushKind.SPRAY, BrushKind.SPATTER, BrushKind.CROSSHATCH,
        BrushKind.HALFTONE, BrushKind.PATTERN, BrushKind.WALL, BrushKind.PENCIL,
        BrushKind.AIRBRUSH, BrushKind.PASTEL, BrushKind.GRAIN, BrushKind.CALLIGRAPHY,
        BrushKind.PEN, BrushKind.MARKER
    )

    private class PackBuilder(private val id: String, private val packName: String) {
        private val list = ArrayList<Brush>()
        private val autoVariant = HashMap<BrushKind, Int>()
        private val used = HashSet<String>()

        fun add(
            name: String, kind: BrushKind,
            width: Float = 1f, opacity: Float = 1f, pressure: Float = 1f,
            spacing: Float = 0.15f, variant: Int? = null, grain: Float = 0f
        ) {
            val v = variant ?: if (kind in VARIANT_KINDS) {
                val next = autoVariant[kind] ?: 0
                autoVariant[kind] = next + 1
                next
            } else 0
            val baseId = "$id.${slugify(name)}"
            var brushId = baseId
            var n = 2
            while (!used.add(brushId)) {
                brushId = "${baseId}_$n"
                n++
            }
            list.add(Brush(brushId, name, packName, kind, width, opacity, pressure, spacing, v, grain))
        }

        fun build(description: String): BrushPack = BrushPack(id, packName, description, list.toList())
    }

    private fun pack(id: String, name: String, description: String, block: PackBuilder.() -> Unit): BrushPack {
        val b = PackBuilder(id, name)
        b.block()
        return b.build(description)
    }

    val packs: List<BrushPack> = listOf(
        pack("basics", "Basics", "") {
            add("Legacy Pencil", BrushKind.PENCIL, 1.0f, 0.9f, 1f, grain = 0.5f)
            add("Airbrush", BrushKind.AIRBRUSH, 2.0f, 0.35f, 0.8f, grain = 0.5f)
            add("Soft Pencil", BrushKind.PENCIL, 0.9f, 0.75f, 1f, grain = 0.35f)
            add("Watercolor", BrushKind.WATERCOLOR, 2.4f, 0.55f, 0.9f, grain = 0.5f)
            add("Hard Pencil", BrushKind.PENCIL, 0.8f, 0.95f, 1f, grain = 0.75f)
            add("Dynamic Pen", BrushKind.CALLIGRAPHY, 1.6f, 1f, 1f)
            add("Dotted", BrushKind.DOTTED, 1.4f, 1f, 0.6f, spacing = 0.8f)
            add("Flat Stroke", BrushKind.MARKER, 1.2f, 0.95f, 0.3f)
            add("Fixed Width", BrushKind.PEN, 1.0f, 1f, 0f)
            add("Wire", BrushKind.WIRE, 0.45f, 1f, 0.2f)
            add("Pen", BrushKind.PEN, 1.0f, 1f, 1f)
            add("Fountain", BrushKind.CALLIGRAPHY, 1.3f, 1f, 1f, variant = 1)
            add("Fill", BrushKind.FILL, 1.0f, 0.9f, 0f)
            add("Marker", BrushKind.MARKER, 2.6f, 0.7f, 0.3f)
        },
        pack("waterful", "Waterful", "An artistic ocean of watercolor") {
            add("Watercolor B1", BrushKind.WATERCOLOR, 3.0f, 0.38f, 0.9f, grain = 0.55f)
            add("Watercolor M3", BrushKind.WATERCOLOR, 2.6f, 0.42f, 0.9f, grain = 0.5f)
            add("Watercolor H1", BrushKind.WATERCOLOR, 3.4f, 0.34f, 0.85f, grain = 0.6f)
            add("Spatter 1", BrushKind.SPATTER, 2.2f, 0.8f, 0.5f, spacing = 0.28f)
            add("Watercolor B2", BrushKind.WATERCOLOR, 2.8f, 0.4f, 0.9f, grain = 0.5f)
            add("Spatter 9", BrushKind.SPATTER, 2.0f, 0.75f, 0.5f, spacing = 0.3f)
            add("Watercolor J1", BrushKind.WATERCOLOR, 3.1f, 0.36f, 0.9f, grain = 0.55f)
            add("Watercolor H2", BrushKind.WATERCOLOR, 3.3f, 0.35f, 0.9f, grain = 0.6f)
            add("Watercolor K1", BrushKind.WATERCOLOR, 2.9f, 0.4f, 0.88f, grain = 0.5f)
            add("Watercolor B3", BrushKind.WATERCOLOR, 2.7f, 0.42f, 0.88f, grain = 0.5f)
            add("Watercolor A1", BrushKind.WATERCOLOR, 3.2f, 0.36f, 0.9f, grain = 0.52f)
            add("Watercolor H3", BrushKind.WATERCOLOR, 3.5f, 0.32f, 0.85f, grain = 0.6f)
            add("Watercolor I1", BrushKind.WATERCOLOR, 2.8f, 0.4f, 0.9f, grain = 0.5f)
            add("Spatter 2", BrushKind.SPATTER, 2.3f, 0.82f, 0.5f, spacing = 0.26f)
            add("Watercolor G2", BrushKind.WATERCOLOR, 3.0f, 0.37f, 0.9f, grain = 0.52f)
            add("Watercolor L1", BrushKind.WATERCOLOR, 2.5f, 0.44f, 0.9f, grain = 0.48f)
            add("Watercolor E1", BrushKind.WATERCOLOR, 3.1f, 0.36f, 0.9f, grain = 0.55f)
            add("Watercolor L3", BrushKind.WATERCOLOR, 2.6f, 0.42f, 0.9f, grain = 0.5f)
            add("Watercolor I2", BrushKind.WATERCOLOR, 2.9f, 0.4f, 0.88f, grain = 0.52f)
            add("Spatter 3", BrushKind.SPATTER, 2.1f, 0.78f, 0.5f, spacing = 0.3f)
            add("Watercolor H4", BrushKind.WATERCOLOR, 3.4f, 0.33f, 0.85f, grain = 0.6f)
            add("Watercolor B4", BrushKind.WATERCOLOR, 2.8f, 0.4f, 0.9f, grain = 0.5f)
            add("Spatter 8", BrushKind.SPATTER, 2.4f, 0.8f, 0.5f, spacing = 0.27f)
            add("Watercolor F1", BrushKind.WATERCOLOR, 3.0f, 0.38f, 0.9f, grain = 0.52f)
            add("Watercolor E2", BrushKind.WATERCOLOR, 3.2f, 0.35f, 0.9f, grain = 0.55f)
            add("Spatter 4", BrushKind.SPATTER, 2.2f, 0.8f, 0.5f, spacing = 0.28f)
            add("Spatter 6", BrushKind.SPATTER, 2.0f, 0.76f, 0.5f, spacing = 0.3f)
            add("Watercolor M2", BrushKind.WATERCOLOR, 2.7f, 0.4f, 0.9f, grain = 0.5f)
            add("Spatter 7", BrushKind.SPATTER, 2.3f, 0.8f, 0.5f, spacing = 0.26f)
            add("Spatter 5", BrushKind.SPATTER, 2.1f, 0.78f, 0.5f, spacing = 0.28f)
            add("Watercolor L2", BrushKind.WATERCOLOR, 2.5f, 0.44f, 0.9f, grain = 0.48f)
            add("Watercolor M1", BrushKind.WATERCOLOR, 2.9f, 0.38f, 0.9f, grain = 0.52f)
            add("Watercolor F2", BrushKind.WATERCOLOR, 3.1f, 0.36f, 0.9f, grain = 0.55f)
            add("Watercolor D1", BrushKind.WATERCOLOR, 2.8f, 0.4f, 0.9f, grain = 0.5f)
            add("Watercolor C1", BrushKind.WATERCOLOR, 3.0f, 0.36f, 0.9f, grain = 0.54f)
            add("Watercolor G1", BrushKind.WATERCOLOR, 3.2f, 0.35f, 0.9f, grain = 0.55f)
        },
        pack("crosshatching", "Crosshatching", "Immediate depth perception") {
            add("Crosshatching Colored Pencil", BrushKind.CROSSHATCH, 1.8f, 0.85f, 0.85f, grain = 0.5f)
            add("Crosshatching Long Strokes", BrushKind.CROSSHATCH, 2.2f, 0.8f, 0.8f, grain = 0.55f)
            add("Crosshatching Dip Pen", BrushKind.CROSSHATCH, 1.4f, 0.9f, 0.9f, grain = 0.4f)
            add("Crosshatching Curved", BrushKind.CROSSHATCH, 2.0f, 0.8f, 0.8f, grain = 0.5f)
            add("Crosshatching Thick Marker 2", BrushKind.CROSSHATCH, 2.8f, 0.8f, 0.6f, grain = 0.45f)
            add("Crosshatching Curved Lines", BrushKind.CROSSHATCH, 2.1f, 0.8f, 0.8f, grain = 0.5f)
            add("Crosshatching Charcoal", BrushKind.CROSSHATCH, 2.6f, 0.75f, 0.8f, grain = 0.65f)
            add("Crosshatching Thick Marker", BrushKind.CROSSHATCH, 2.6f, 0.82f, 0.6f, grain = 0.45f)
            add("Crosshatching Split Lines", BrushKind.CROSSHATCH, 2.0f, 0.8f, 0.8f, grain = 0.5f)
            add("Crosshatching Pen", BrushKind.CROSSHATCH, 1.5f, 0.9f, 0.9f, grain = 0.4f)
            add("Crosshatching Sparse", BrushKind.CROSSHATCH, 2.4f, 0.75f, 0.8f, grain = 0.5f)
            add("Crosshatching Thin Pen", BrushKind.CROSSHATCH, 1.1f, 0.9f, 0.9f, grain = 0.4f)
            add("Crosshatching Grainy", BrushKind.CROSSHATCH, 2.0f, 0.8f, 0.8f, grain = 0.65f)
            add("Crosshatching Fountain Pen", BrushKind.CROSSHATCH, 1.6f, 0.9f, 0.9f, grain = 0.4f)
        },
        pack("inkblot", "Ink and Blot Textures", "Texture with ink, sponge and spray") {
            add("Ink Wash", BrushKind.WATERCOLOR, 3.0f, 0.45f, 0.8f, grain = 0.4f)
            add("Charcoal Smudge", BrushKind.GRAIN, 2.2f, 0.5f, 0.7f, grain = 0.6f)
            add("Sponge Block", BrushKind.GRAIN, 2.6f, 0.45f, 0.6f, grain = 0.7f)
            add("Ink Stains", BrushKind.WATERCOLOR, 2.8f, 0.5f, 0.5f, grain = 0.6f)
            add("Rough Grit", BrushKind.GRAIN, 2.0f, 0.55f, 0.8f, grain = 0.8f)
            add("Spray Blot", BrushKind.SPRAY, 2.4f, 0.65f, 0.4f, spacing = 0.22f, grain = 0.6f)
            add("Sponge Grit", BrushKind.GRAIN, 2.2f, 0.5f, 0.6f, grain = 0.75f)
            add("Sponge", BrushKind.GRAIN, 2.4f, 0.5f, 0.6f, grain = 0.6f)
            add("Spray Block", BrushKind.SPRAY, 2.6f, 0.5f, 0.3f, spacing = 0.2f, grain = 0.5f)
            add("Sponge Dab", BrushKind.GRAIN, 2.4f, 0.55f, 0.7f, grain = 0.7f)
            add("Charcoal Block", BrushKind.CHARCOAL, 2.8f, 0.65f, 0.8f, grain = 0.7f)
            add("Fine Grit", BrushKind.GRAIN, 1.2f, 0.6f, 0.8f, grain = 0.85f)
            add("Hatch Grit", BrushKind.CROSSHATCH, 1.8f, 0.6f, 0.7f, grain = 0.8f)
            add("Flecked Grit", BrushKind.GRAIN, 1.8f, 0.65f, 0.6f, grain = 0.8f)
        },
        pack("halftones", "Halftones", "Emulate the aesthetics of offset printing") {
            add("Hatch 4", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Crosshatch 4", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Hatch 1", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 6", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 1", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Hatch 2", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 4", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Hatch 3", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 5", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Crosshatch 1", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 2", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Dots 3", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Crosshatch 2", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
            add("Crosshatch 3", BrushKind.HALFTONE, 2.4f, 0.85f, 0.5f, grain = 0.5f)
        },
        pack("memphis", "Memphis Patterns", "Fight seriousness with playful patterns") {
            add("Memphis 18", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 5", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 14", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 11", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 20", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 12", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 8", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 9", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 21", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 6", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 17", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 2", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 3", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 16", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 4", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 10", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 7", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 15", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 19", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 1", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
            add("Memphis 13", BrushKind.PATTERN, 3.2f, 0.9f, 0.4f)
        },
        pack("exteriorwalls", "Exterior Walls", "Apply materials to your projection views") {
            add("Concrete Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Board Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Natural Stone Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Panel Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Steel Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Ledge Stone Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Plaster Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Slat Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
            add("Lava Stone Wall", BrushKind.WALL, 4.0f, 0.85f, 0.4f)
        },
        pack("tiling", "Tiling Patterns", "Interior elements for floor and wall") {
            val names = listOf(
                "Metro Stackbond", "Metro Offsetbond", "Basket Weave 2", "Metro Runningbond",
                "Metro Straight Herringbone", "Square Stackbond", "Metro Traditional Herringbone",
                "Metro Crosshatch", "Rhombus 1", "Herringbone Parquet", "Rhombus 2", "Chevron Parquet",
                "Hexagon", "Metro Vertical Offsetbond", "Metro Vertical Stackbond", "Square Diamond",
                "Wood Parquet 3", "Hopscotch", "Square Offset", "Wood Parquet 1", "Roman",
                "Basket Weave 1", "Wood Parquet 2", "Double Straight Herringbone", "Ogee Drop Straight Set"
            )
            names.forEachIndexed { i, n ->
                add(n, BrushKind.PATTERN, 5.0f, 0.85f, 0.3f, variant = 100 + i)
            }
        },
        pack("pencils", "Pencils", "Sketch out the base for your design with these pencils") {
            add("Graphite Stick Square", BrushKind.PENCIL, 3.0f, 0.75f, 1f, grain = 0.5f)
            add("2H Solid Graphite Pencil", BrushKind.PENCIL, 1.2f, 0.5f, 1f, grain = 0.3f)
            add("4B Solid Graphite Pencil", BrushKind.PENCIL, 1.8f, 0.85f, 1f, grain = 0.6f)
            add("Graphite Stick Round", BrushKind.PENCIL, 2.8f, 0.75f, 1f, grain = 0.5f)
            add("Knife Sharpened Pencil", BrushKind.PENCIL, 1.4f, 0.7f, 1f, grain = 0.4f)
            add("Carpenters Pencil", BrushKind.PENCIL, 2.2f, 0.65f, 1f, grain = 0.45f)
            add("Mechanical Pencil", BrushKind.PENCIL, 1.0f, 0.85f, 1f, grain = 0.25f)
        },
        pack("airbrushes", "Airbrushes", "Smoothly flowing airbrushes for digital art") {
            add("Medium Airbrush", BrushKind.AIRBRUSH, 2.2f, 0.35f, 0.8f, grain = 0.4f)
            add("Soft Airbrush", BrushKind.AIRBRUSH, 3.0f, 0.25f, 0.7f, grain = 0.3f)
            add("Dynamic Airbrush", BrushKind.AIRBRUSH, 1.8f, 0.4f, 1f, grain = 0.45f)
            add("Flat Airbrush", BrushKind.AIRBRUSH, 2.0f, 0.35f, 0.5f, grain = 0.4f)
            add("Hard Airbrush", BrushKind.AIRBRUSH, 1.8f, 0.55f, 0.8f, grain = 0.2f)
        },
        pack("spraypaints", "Spray Paints", "Bring edge to your illustrations") {
            add("Medium Spray", BrushKind.SPRAY, 2.4f, 0.75f, 0.6f, spacing = 0.2f, grain = 0.4f)
            add("Spatter", BrushKind.SPATTER, 2.4f, 0.8f, 0.4f, spacing = 0.28f, grain = 0.5f)
            add("Fat Spray", BrushKind.SPRAY, 3.2f, 0.7f, 0.6f, spacing = 0.2f, grain = 0.5f)
            add("Side Spray", BrushKind.SPRAY, 2.0f, 0.7f, 0.5f, spacing = 0.22f, grain = 0.45f)
            add("Flat Spray", BrushKind.SPRAY, 2.4f, 0.65f, 0.4f, spacing = 0.18f, grain = 0.4f)
            add("Fine Spray", BrushKind.SPRAY, 1.4f, 0.7f, 0.7f, spacing = 0.16f, grain = 0.35f)
        },
        pack("pastels", "Pastels", "Seize the delicate nature of digital pigments") {
            add("Pastel Pencil", BrushKind.PASTEL, 1.6f, 0.8f, 1f, grain = 0.6f)
            add("Oil Pastel", BrushKind.PASTEL, 3.0f, 0.9f, 0.8f, grain = 0.5f)
            add("Charcoal", BrushKind.PASTEL, 2.6f, 0.8f, 0.8f, grain = 0.7f)
            add("Dry Pastel", BrushKind.PASTEL, 2.8f, 0.75f, 0.7f, grain = 0.75f)
            add("Chalk", BrushKind.PASTEL, 2.2f, 0.8f, 0.8f, grain = 0.7f)
        },
        pack("pens", "Pens", "Digital designer's new best friends") {
            add("Felt Tip Pen", BrushKind.MARKER, 1.4f, 0.95f, 0.7f)
            add("Brush Pen Soft", BrushKind.CALLIGRAPHY, 2.0f, 0.9f, 1f, variant = 10)
            add("Brush Pen Medium", BrushKind.CALLIGRAPHY, 1.8f, 0.95f, 1f, variant = 11)
            add("Brush Pen Firm", BrushKind.CALLIGRAPHY, 1.5f, 1f, 1f, variant = 12)
            add("Ballpoint Pen", BrushKind.PEN, 0.7f, 0.9f, 1f, grain = 0.1f)
            add("Felt Tip Marker", BrushKind.MARKER, 2.4f, 0.85f, 0.4f)
            add("Gel Pen", BrushKind.PEN, 1.0f, 1f, 1f)
        },
        pack("demo", "Demo Pack", "") {
            add("oil pastel 1 reveal type", BrushKind.PASTEL, 3.0f, 0.85f, 0.8f, grain = 0.5f)
            add("oil pastel 1 reveal type", BrushKind.PASTEL, 3.0f, 0.85f, 0.8f, grain = 0.5f)
            add("Felt Tip Pen", BrushKind.MARKER, 1.4f, 0.95f, 0.7f)
            add("Felt Tip Pen", BrushKind.MARKER, 1.4f, 0.95f, 0.7f)
            add("Pressure 1", BrushKind.CALLIGRAPHY, 1.8f, 1f, 1f)
        }
    )

    /** كل الفرش بترتيب الحزم. */
    val brushes: List<Brush> = packs.flatMap { it.brushes }

    private val index: Map<String, Brush> = brushes.associateBy { it.id }

    /** يرجع الفرشاة المطلوبة أو القلم الافتراضي عند معرف غير معروف. */
    fun brush(id: String?): Brush = id?.let { index[it] } ?: index.getValue(DEFAULT_ID)

    fun exists(id: String?): Boolean = id != null && index.containsKey(id)

    fun packOf(id: String?): BrushPack? = packs.firstOrNull { p -> p.brushes.any { it.id == id } }

    /** أسماء أدوات حزمة Tools كما وردت في فهرس التطبيق الأصلي. */
    val toolPackNames: List<String> = listOf(
        "Text", "Soft Mask", "Hard Mask", "Selection", "Rotate", "Zoom", "Slice", "Pan"
    )
}

private fun slugify(name: String): String {
    val sb = StringBuilder()
    for (ch in name.lowercase()) {
        if (ch.isLetterOrDigit()) sb.append(ch)
        else if (sb.isNotEmpty() && sb.last() != '_') sb.append('_')
    }
    return sb.toString().trim('_').ifEmpty { "brush" }
}
