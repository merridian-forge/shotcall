package shotcall.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.browser.document
import org.w3c.dom.BUTT
import org.w3c.dom.CanvasLineCap
import org.w3c.dom.CanvasLineJoin
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.BOTTOM
import org.w3c.dom.CENTER
import org.w3c.dom.CanvasTextAlign
import org.w3c.dom.CanvasTextBaseline
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.LEFT
import org.w3c.dom.MIDDLE
import org.w3c.dom.ROUND
import shotcall.model.Fitting
import shotcall.model.GameMap
import shotcall.model.Zone

/** Colours of the building. The pieces that move on it keep theirs in MapView. */
private object Plan {
    const val GROUND = "#0a0f15"
    const val GRID = "rgba(143, 160, 179, 0.05)"
    const val SLAB = "#111922"
    const val SLAB_EDGE = "#22303e"
    const val CURB = "#2c3c4e"
    const val WALL_TOP = "#6b849d"
    const val WALL_LIP = "#93abc2"
    const val WALL_FACE = "#2b3b4d"
    const val POST = "#b9c9d8"
    const val SEAM = "rgba(255, 255, 255, 0.035)"
    const val PLATE = "rgba(0, 0, 0, 0.22)"
    const val FRAME = "rgba(143, 160, 179, 0.38)"
    const val YARD = "rgba(143, 160, 179, 0.16)"
    const val PASSAGE = "#18222e"
    const val LANE = "rgba(143, 160, 179, 0.16)"
    const val ROOM_TOP = "#2e4460"
    const val ROOM_BOTTOM = "#22354b"
    const val PAD_TOP = "#403d33"
    const val PAD_BOTTOM = "#2c2f33"
    const val FIXTURE = "rgba(170, 192, 216, 0.34)"
    const val FIXTURE_FILL = "rgba(170, 192, 216, 0.10)"
    const val HAZARD = "rgba(255, 193, 69, 0.42)"
    const val HAZARD_FAINT = "rgba(255, 193, 69, 0.26)"
    const val HEAT = "255, 122, 60"
    const val COOLANT = "rgba(95, 212, 196, 0.34)"
    const val LAMP = "rgba(76, 201, 240, 0.55)"
}

/** Height of the walls, as a share of the short side of the frame: the plan is seen from the south, a little from above. */
internal const val WALL_RISE = 0.016

/** Centre and radius of the crucible in a furnace room, shared with the glow that flickers over it. */
internal fun crucible(floor: Box): Triple<Double, Double, Double> {
    val radius = min(floor.w, floor.h) * 0.24
    return Triple(floor.right - radius * 1.25, floor.y + radius * 1.25, radius)
}

/** A rectangle of the frame, in CSS pixels. */
internal class Box(val x: Double, val y: Double, val w: Double, val h: Double) {
    val right get() = x + w
    val bottom get() = y + h
    val centreX get() = x + w / 2
    val centreY get() = y + h / 2
    fun inset(by: Double) = Box(x + by, y + by, max(w - by * 2, 0.0), max(h - by * 2, 0.0))
}

/**
 * The building the round is played in, drawn as a floor plan: slab, corridors, rooms and what stands in them.
 * Nothing here changes during a round, so it is painted once per size and copied every frame.
 */
internal class FloorPlan(private val map: GameMap) {
    private val layer = document.createElement("canvas") as HTMLCanvasElement
    private val context = layer.getContext("2d") as CanvasRenderingContext2D
    private var painted = ""
    private var width = 0.0
    private var height = 0.0

    fun paint(target: CanvasRenderingContext2D, width: Double, height: Double, ratio: Double) {
        val wanted = "$width $height $ratio"
        if (wanted != painted) {
            layer.width = ceil(width * ratio).toInt()
            layer.height = ceil(height * ratio).toInt()
            context.setTransform(ratio, 0.0, 0.0, ratio, 0.0, 0.0)
            this.width = width
            this.height = height
            render()
            painted = wanted
        }
        target.drawImage(layer, 0.0, 0.0, width, height)
    }

    private val unit get() = min(width, height)
    private fun px(x: Double) = x / 100 * width
    private fun py(y: Double) = y / 100 * height
    private fun box(zone: Zone) = Box(px(zone.x - zone.w / 2), py(zone.y - zone.h / 2), px(zone.w), py(zone.h))

    init {
        // Lettering painted before the web font arrives would stay in the fallback face: paint again once it is there.
        val fonts = document.asDynamic().fonts
        if (fonts != null) fonts.ready.then { painted = "" }
    }

    private val passage get() = unit * 0.05
    private val wall get() = max(unit * 0.009, 3.0)
    private val rise get() = unit * WALL_RISE

    private fun render() {
        val grain = Grain(map.id.hashCode())
        ground()
        yard()
        slab(grain)
        corridors(passage + max(unit * 0.012, 4.0), Plan.CURB)
        corridors(passage, Plan.PASSAGE)
        plates()
        lanes()
        for (zone in map.zones) room(zone, grain)
        for (zone in map.zones) walls(zone)
        frame()
    }

    private fun room(zone: Zone, grain: Grain) {
        val floor = box(zone)
        val isPad = zone.id in map.pads
        context.save()
        context.beginPath()
        context.rect(floor.x, floor.y, floor.w, floor.h)
        context.clip()
        val shade = context.createLinearGradient(0.0, floor.y, 0.0, floor.bottom)
        shade.addColorStop(0.0, if (isPad) Plan.PAD_TOP else Plan.ROOM_TOP)
        shade.addColorStop(1.0, if (isPad) Plan.PAD_BOTTOM else Plan.ROOM_BOTTOM)
        context.fillStyle = shade
        context.fillRect(floor.x, floor.y, floor.w, floor.h)
        tiles(floor)
        speckle(floor, grain, (floor.w * floor.h / 90).toInt())
        // A lamp over the middle of the room.
        val lamp = context.createRadialGradient(floor.centreX, floor.centreY, 0.0, floor.centreX, floor.centreY, max(floor.w, floor.h) * 0.62)
        lamp.addColorStop(0.0, if (isPad) "rgba(255, 214, 140, 0.20)" else "rgba(150, 190, 235, 0.20)")
        lamp.addColorStop(1.0, "rgba(0, 0, 0, 0)")
        context.fillStyle = lamp
        context.fillRect(floor.x, floor.y, floor.w, floor.h)

        context.lineCap = CanvasLineCap.ROUND
        context.lineJoin = CanvasLineJoin.ROUND
        context.lineWidth = max(unit * 0.0022, 1.0)
        context.strokeStyle = Plan.FIXTURE
        context.fillStyle = Plan.FIXTURE_FILL
        if (isPad) pad(floor) else furnish(zone.fitting, floor)

        // The walls keep the light off the floor at their foot.
        val reach = unit * 0.022
        val north = context.createLinearGradient(0.0, floor.y, 0.0, floor.y + reach)
        north.addColorStop(0.0, "rgba(0, 0, 0, 0.30)")
        north.addColorStop(1.0, "rgba(0, 0, 0, 0)")
        context.fillStyle = north
        context.fillRect(floor.x, floor.y, floor.w, reach)
        for (side in listOf(floor.x to floor.x + reach, floor.right to floor.right - reach)) {
            val dark = context.createLinearGradient(side.first, 0.0, side.second, 0.0)
            dark.addColorStop(0.0, "rgba(0, 0, 0, 0.16)")
            dark.addColorStop(1.0, "rgba(0, 0, 0, 0)")
            context.fillStyle = dark
            context.fillRect(min(side.first, side.second), floor.y, reach, floor.h)
        }
        context.restore()
    }

    /** Floor slabs: a seam every few steps, both ways. */
    private fun tiles(floor: Box) {
        val step = unit * 0.034
        context.strokeStyle = Plan.SEAM
        context.lineWidth = 1.0
        context.beginPath()
        var x = floor.x + step
        while (x < floor.right) {
            context.moveTo(x, floor.y); context.lineTo(x, floor.bottom)
            x += step
        }
        var y = floor.y + step
        while (y < floor.bottom) {
            context.moveTo(floor.x, y); context.lineTo(floor.right, y)
            y += step
        }
        context.stroke()
    }

    /** Wear on a floor: [count] small marks, some lighter and some darker than the concrete. */
    private fun speckle(area: Box, grain: Grain, count: Int) {
        repeat(count) {
            val x = area.x + grain.next() * area.w
            val y = area.y + grain.next() * area.h
            val size = 0.6 + grain.next() * 1.2
            context.fillStyle = if (grain.next() < 0.5) "rgba(255, 255, 255, 0.05)" else "rgba(0, 0, 0, 0.16)"
            context.fillRect(x, y, size, size)
        }
    }

    /** One side of a room, as the stretches of wall left between its doorways. */
    private fun stretches(from: Double, to: Double, doors: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val left = mutableListOf<Pair<Double, Double>>()
        var at = from
        for ((open, shut) in doors.sortedBy { it.first }) {
            if (open > at) left += at to min(open, to)
            at = max(at, shut)
            if (at >= to) break
        }
        if (at < to) left += at to to
        return left.filter { it.second - it.first > 1.0 }
    }

    /** The walls of a room, standing [rise] high, with a doorway wherever a corridor arrives. */
    private fun walls(zone: Zone) {
        val room = box(zone)
        // Doorways per side: 0 north, 1 east, 2 south, 3 west.
        val doors = List(4) { mutableListOf<Pair<Double, Double>>() }
        for (path in map.paths) {
            val other = when (zone.id) {
                path.from -> map.zone(path.to)
                path.to -> map.zone(path.from)
                else -> null
            } ?: continue
            val dx = px(other.x) - room.centreX
            val dy = py(other.y) - room.centreY
            val length = hypot(dx, dy)
            if (length <= 0.0) continue
            val alongX = if (dx != 0.0) room.w / 2 / abs(dx) else Double.MAX_VALUE
            val alongY = if (dy != 0.0) room.h / 2 / abs(dy) else Double.MAX_VALUE
            if (alongX < alongY) {
                val y = room.centreY + dy * alongX
                val half = passage / 2 * length / abs(dx)
                doors[if (dx > 0) 1 else 3] += (y - half) to (y + half)
            } else {
                val x = room.centreX + dx * alongY
                val half = passage / 2 * length / abs(dy)
                doors[if (dy > 0) 2 else 0] += (x - half) to (x + half)
            }
        }
        val thick = wall
        val north = stretches(room.x - thick / 2, room.right + thick / 2, doors[0])
        val south = stretches(room.x - thick / 2, room.right + thick / 2, doors[2])
        val east = stretches(room.y, room.bottom, doors[1])
        val west = stretches(room.y, room.bottom, doors[3])

        // Painted from the back of the room to the front, so nearer walls hide what stands behind them.
        north.forEach { (from, to) -> across(from, to, room.y, thick) }
        for ((x, pieces) in listOf(room.x to west, room.right to east)) {
            pieces.forEach { (from, to) -> along(x, from, to, thick) }
        }
        south.forEach { (from, to) -> across(from, to, room.bottom, thick) }
    }

    /** A wall running east to west: its south face, then its top. */
    private fun across(from: Double, to: Double, y: Double, thick: Double) {
        val face = context.createLinearGradient(0.0, y - rise, 0.0, y + thick / 2)
        face.addColorStop(0.0, "#3a4d63")
        face.addColorStop(1.0, Plan.WALL_FACE)
        context.fillStyle = face
        context.fillRect(from, y - thick / 2 - rise, to - from, thick + rise)
        top(from, y - thick / 2 - rise, to - from, thick)
        posts(from, to, y - rise, horizontal = true)
    }

    /** A wall running north to south: only its top and its south end show. */
    private fun along(x: Double, from: Double, to: Double, thick: Double) {
        context.fillStyle = Plan.WALL_FACE
        context.fillRect(x - thick / 2, from - rise, thick, to - from + rise)
        top(x - thick / 2, from - rise, thick, to - from)
        posts(from, to, x, horizontal = false)
    }

    private fun top(x: Double, y: Double, w: Double, h: Double) {
        context.fillStyle = Plan.WALL_TOP
        context.fillRect(x, y, w, h)
        context.fillStyle = Plan.WALL_LIP
        context.fillRect(x, y, w, 1.0)
    }

    /** A bright cap on both ends of a stretch of wall: the jambs of the doorways. */
    private fun posts(from: Double, to: Double, across: Double, horizontal: Boolean) {
        val size = max(wall * 0.9, 3.0)
        context.fillStyle = Plan.POST
        for (end in listOf(from, to - size)) {
            if (horizontal) context.fillRect(end, across - size / 2, size, size)
            else context.fillRect(across - size / 2, end - rise, size, size)
        }
    }

    private fun ground() {
        context.fillStyle = Plan.GROUND
        context.fillRect(0.0, 0.0, width, height)
        val cell = unit * 0.05
        context.strokeStyle = Plan.GRID
        context.lineWidth = 1.0
        context.beginPath()
        var x = width / 2 % cell
        while (x <= width) {
            context.moveTo(x, 0.0); context.lineTo(x, height)
            x += cell
        }
        var y = height / 2 % cell
        while (y <= height) {
            context.moveTo(0.0, y); context.lineTo(width, y)
            y += cell
        }
        context.stroke()
        // Darker towards the corners, so the eye stays on the building.
        val shade = context.createRadialGradient(width / 2, height / 2, unit * 0.3, width / 2, height / 2, max(width, height) * 0.75)
        shade.addColorStop(0.0, "rgba(10, 15, 21, 0)")
        shade.addColorStop(1.0, "rgba(10, 15, 21, 0.85)")
        context.fillStyle = shade
        context.fillRect(0.0, 0.0, width, height)
    }

    /** What reaches the building from outside: the siding into the dock, the flue of the furnace, the coolant main. */
    private fun yard() {
        context.strokeStyle = Plan.YARD
        context.lineWidth = max(unit * 0.003, 1.0)
        context.lineCap = CanvasLineCap.BUTT
        context.setLineDash(emptyArray())
        for (zone in map.zones) {
            val room = box(zone)
            when (zone.fitting) {
                Fitting.DOCK -> {
                    val gauge = unit * 0.022
                    context.beginPath()
                    for (rail in listOf(room.centreY - gauge / 2, room.centreY + gauge / 2)) {
                        context.moveTo(0.0, rail); context.lineTo(room.x, rail)
                    }
                    var x = unit * 0.01
                    while (x < room.x) {
                        context.moveTo(x, room.centreY - gauge * 0.8); context.lineTo(x, room.centreY + gauge * 0.8)
                        x += unit * 0.016
                    }
                    context.stroke()
                }
                Fitting.FURNACE -> {
                    val (x, _, radius) = crucible(room)
                    context.beginPath()
                    context.moveTo(x - radius * 0.5, room.y); context.lineTo(x - radius * 0.5, 0.0)
                    context.moveTo(x + radius * 0.5, room.y); context.lineTo(x + radius * 0.5, 0.0)
                    context.stroke()
                }
                Fitting.COOLANT -> {
                    val x = room.x + room.w * 0.3
                    context.beginPath()
                    context.moveTo(x, room.bottom); context.lineTo(x, height)
                    context.moveTo(x + unit * 0.012, room.bottom); context.lineTo(x + unit * 0.012, height)
                    context.stroke()
                }
                else -> Unit
            }
        }
    }

    /**
     * The concrete everything stands on: rooms and corridors grown until they merge into one footprint,
     * with a shadow under it, panel seams and wear on it.
     */
    private fun slab(grain: Grain) {
        val sheet = document.createElement("canvas") as HTMLCanvasElement
        sheet.width = layer.width
        sheet.height = layer.height
        val main = context
        val pen = sheet.getContext("2d") as CanvasRenderingContext2D
        pen.setTransform(layer.width / width, 0.0, 0.0, layer.height / height, 0.0, 0.0)
        footprint(pen, 1.5, Plan.SLAB_EDGE)
        footprint(pen, 0.0, Plan.SLAB)
        // Only where the slab already is.
        pen.globalCompositeOperation = "source-atop"
        val step = unit * 0.1
        pen.strokeStyle = "rgba(255, 255, 255, 0.028)"
        pen.lineWidth = 1.0
        pen.beginPath()
        var x = step / 2
        while (x < width) {
            pen.moveTo(x, 0.0); pen.lineTo(x, height)
            x += step
        }
        var y = step / 2
        while (y < height) {
            pen.moveTo(0.0, y); pen.lineTo(width, y)
            y += step
        }
        pen.stroke()
        repeat(14) {
            val cx = grain.next() * width
            val cy = grain.next() * height
            val radius = unit * (0.03 + grain.next() * 0.06)
            val stain = pen.createRadialGradient(cx, cy, 0.0, cx, cy, radius)
            stain.addColorStop(0.0, "rgba(0, 0, 0, 0.22)")
            stain.addColorStop(1.0, "rgba(0, 0, 0, 0)")
            pen.fillStyle = stain
            pen.fillRect(cx - radius, cy - radius, radius * 2, radius * 2)
        }
        repeat((width * height / 260).toInt()) {
            pen.fillStyle = if (grain.next() < 0.5) "rgba(255, 255, 255, 0.045)" else "rgba(0, 0, 0, 0.14)"
            pen.fillRect(grain.next() * width, grain.next() * height, 1.0, 1.0)
        }
        main.shadowColor = "rgba(0, 0, 0, 0.7)"
        main.shadowBlur = unit * 0.04
        main.shadowOffsetY = unit * 0.012
        main.drawImage(sheet, 0.0, 0.0, width, height)
        main.shadowColor = "transparent"
        main.shadowBlur = 0.0
        main.shadowOffsetY = 0.0
    }

    private fun footprint(pen: CanvasRenderingContext2D, grow: Double, colour: String) {
        val margin = unit * 0.03 + grow
        pen.fillStyle = colour
        for (zone in map.zones) {
            val around = box(zone)
            val r = unit * 0.02
            val x = around.x - margin
            val y = around.y - margin - rise
            val w = around.w + margin * 2
            val h = around.h + margin * 2 + rise
            pen.beginPath()
            pen.moveTo(x + r, y)
            pen.lineTo(x + w - r, y); pen.lineTo(x + w, y + r)
            pen.lineTo(x + w, y + h - r); pen.lineTo(x + w - r, y + h)
            pen.lineTo(x + r, y + h); pen.lineTo(x, y + h - r)
            pen.lineTo(x, y + r)
            pen.closePath()
            pen.fill()
        }
        pen.strokeStyle = colour
        pen.lineWidth = unit * 0.106 + grow * 2
        pen.lineCap = CanvasLineCap.ROUND
        for (path in map.paths) {
            val from = map.zone(path.from) ?: continue
            val to = map.zone(path.to) ?: continue
            pen.beginPath()
            pen.moveTo(px(from.x), py(from.y))
            pen.lineTo(px(to.x), py(to.y))
            pen.stroke()
        }
    }

    /** Steel plates across every corridor: a joint every few steps. */
    private fun plates() {
        context.strokeStyle = Plan.PLATE
        context.lineWidth = passage
        context.lineCap = CanvasLineCap.BUTT
        context.setLineDash(arrayOf(1.2, unit * 0.022))
        for (path in map.paths) {
            val from = map.zone(path.from) ?: continue
            val to = map.zone(path.to) ?: continue
            context.beginPath()
            context.moveTo(px(from.x), py(from.y))
            context.lineTo(px(to.x), py(to.y))
            context.stroke()
        }
        context.setLineDash(emptyArray())
    }

    /** The border of a tactical display: corner brackets, a graticule, the name of the site and north. */
    private fun frame() {
        val inset = unit * 0.016
        val arm = unit * 0.035
        context.strokeStyle = Plan.FRAME
        context.fillStyle = Plan.FRAME
        context.lineWidth = max(unit * 0.003, 1.5)
        context.lineCap = CanvasLineCap.BUTT
        context.beginPath()
        for ((cx, sx) in listOf(inset to 1.0, width - inset to -1.0)) {
            for ((cy, sy) in listOf(inset to 1.0, height - inset to -1.0)) {
                context.moveTo(cx + arm * sx, cy); context.lineTo(cx, cy); context.lineTo(cx, cy + arm * sy)
            }
        }
        context.stroke()

        val size = max(unit * 0.017, 8.0)
        context.font = "600 ${size}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.lineWidth = 1.0
        context.textBaseline = CanvasTextBaseline.MIDDLE
        context.textAlign = CanvasTextAlign.CENTER
        val columns = 12
        context.beginPath()
        for (column in 1 until columns) {
            val x = width * column / columns
            context.moveTo(x, height - inset); context.lineTo(x, height - inset - unit * 0.008)
            context.moveTo(x, inset); context.lineTo(x, inset + unit * 0.008)
        }
        val rows = 8
        for (row in 1 until rows) {
            val y = height * row / rows
            context.moveTo(inset, y); context.lineTo(inset + unit * 0.008, y)
            context.moveTo(width - inset, y); context.lineTo(width - inset - unit * 0.008, y)
        }
        context.stroke()
        context.globalAlpha = 0.75
        for (column in 0 until columns) {
            context.fillText(('A' + column).toString(), width * (column + 0.5) / columns, height - inset - size * 0.5)
        }
        for (row in 0 until rows) {
            context.fillText("${row + 1}", width - inset - size * 0.6, height * (row + 0.5) / rows)
        }
        context.globalAlpha = 1.0

        // Site name, top left.
        context.textAlign = CanvasTextAlign.LEFT
        context.textBaseline = CanvasTextBaseline.BOTTOM
        val title = max(unit * 0.03, 12.0)
        context.font = "700 ${title}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.fillStyle = "rgba(233, 238, 244, 0.72)"
        val left = inset + unit * 0.014
        val base = inset + unit * 0.012 + title
        context.fillText(map.name.uppercase(), left, base)
        context.font = "600 ${size}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.fillStyle = Plan.FRAME
        context.fillText("GROUND FLOOR", left, base + size * 1.25)

        // North, bottom left.
        val nx = inset + unit * 0.04
        val ny = height - inset - unit * 0.07
        val reach = unit * 0.026
        context.strokeStyle = Plan.FRAME
        context.lineWidth = 1.0
        context.beginPath()
        context.arc(nx, ny, reach, 0.0, 2 * PI)
        context.stroke()
        context.beginPath()
        context.moveTo(nx, ny - reach * 0.82)
        context.lineTo(nx + reach * 0.3, ny + reach * 0.45)
        context.lineTo(nx, ny + reach * 0.2)
        context.lineTo(nx - reach * 0.3, ny + reach * 0.45)
        context.closePath()
        context.fillStyle = "rgba(233, 238, 244, 0.72)"
        context.fill()
        context.textAlign = CanvasTextAlign.CENTER
        context.textBaseline = CanvasTextBaseline.BOTTOM
        context.fillStyle = Plan.FRAME
        context.fillText("N", nx, ny - reach * 1.1)
    }

    private fun corridors(thickness: Double, colour: String) {
        context.strokeStyle = colour
        context.lineWidth = thickness
        context.lineCap = CanvasLineCap.ROUND
        context.setLineDash(emptyArray())
        for (path in map.paths) {
            val from = map.zone(path.from) ?: continue
            val to = map.zone(path.to) ?: continue
            context.beginPath()
            context.moveTo(px(from.x), py(from.y))
            context.lineTo(px(to.x), py(to.y))
            context.stroke()
        }
    }

    /** A dashed centre line down every corridor, as painted on a factory floor. */
    private fun lanes() {
        context.strokeStyle = Plan.LANE
        context.lineWidth = max(unit * 0.002, 1.0)
        context.setLineDash(arrayOf(unit * 0.012, unit * 0.012))
        for (path in map.paths) {
            val from = map.zone(path.from) ?: continue
            val to = map.zone(path.to) ?: continue
            context.beginPath()
            context.moveTo(px(from.x), py(from.y))
            context.lineTo(px(to.x), py(to.y))
            context.stroke()
        }
        context.setLineDash(emptyArray())
    }

    private fun furnish(fitting: Fitting, floor: Box) = when (fitting) {
        Fitting.PLAIN -> Unit
        Fitting.DOCK -> dock(floor)
        Fitting.CRANE -> crane(floor)
        Fitting.GRATING -> grating(floor)
        Fitting.TUNNEL -> tunnel(floor)
        Fitting.FURNACE -> furnace(floor)
        Fitting.COOLANT -> coolant(floor)
        Fitting.CONSOLES -> consoles(floor)
        Fitting.DESKS -> desks(floor)
    }

    /** Where the relay is armed: a hazard border and a landing mark. */
    private fun pad(floor: Box) {
        val border = unit * 0.014
        hazard(Box(floor.x, floor.y, floor.w, border))
        hazard(Box(floor.x, floor.bottom - border, floor.w, border))
        hazard(Box(floor.x, floor.y + border, border, floor.h - border * 2))
        hazard(Box(floor.right - border, floor.y + border, border, floor.h - border * 2))
        val reach = min(floor.w, floor.h) * 0.3
        context.strokeStyle = Plan.HAZARD_FAINT
        context.lineWidth = max(unit * 0.004, 1.5)
        polygon(floor.centreX, floor.centreY, reach, 6)
        context.stroke()
        context.lineWidth = max(unit * 0.002, 1.0)
        polygon(floor.centreX, floor.centreY, reach * 0.62, 6)
        context.stroke()
    }

    /** Diagonal warning stripes filling [band]. */
    private fun hazard(band: Box) {
        context.save()
        context.beginPath()
        context.rect(band.x, band.y, band.w, band.h)
        context.clip()
        val lean = min(band.w, band.h)
        val step = lean * 1.6
        context.strokeStyle = Plan.HAZARD
        context.lineWidth = lean * 0.55
        context.lineCap = CanvasLineCap.BUTT
        context.beginPath()
        if (band.w >= band.h) {
            var x = band.x - lean
            while (x < band.right + lean) {
                context.moveTo(x, band.bottom + 1); context.lineTo(x + lean, band.y - 1)
                x += step
            }
        } else {
            var y = band.y - lean
            while (y < band.bottom + lean) {
                context.moveTo(band.x - 1, y + lean); context.lineTo(band.right + 1, y)
                y += step
            }
        }
        context.stroke()
        context.restore()
    }

    /** Loading dock: a striped bay along the outer wall and crates waiting in two corners. */
    private fun dock(floor: Box) {
        hazard(Box(floor.x, floor.y, unit * 0.014, floor.h))
        val side = unit * 0.036
        val gap = side * 0.16
        val left = floor.x + unit * 0.014 + gap * 2
        crate(left, floor.y + gap * 2, side)
        crate(left + side + gap, floor.y + gap * 2, side)
        crate(left, floor.y + gap * 3 + side, side * 0.8)
        crate(floor.right - side - gap * 2, floor.bottom - side - gap * 2, side)
        crate(floor.right - side * 1.8 - gap * 3, floor.bottom - side * 0.8 - gap * 2, side * 0.8)
    }

    private fun crate(x: Double, y: Double, side: Double) {
        rounded(Box(x, y, side, side), side * 0.1)
        context.fill()
        context.stroke()
        context.beginPath()
        context.moveTo(x + side * 0.18, y + side * 0.18); context.lineTo(x + side * 0.82, y + side * 0.82)
        context.moveTo(x + side * 0.82, y + side * 0.18); context.lineTo(x + side * 0.18, y + side * 0.82)
        context.stroke()
    }

    /** Crane hall: two rails along the long walls and the gantry that rides them. */
    private fun crane(floor: Box) {
        val top = floor.y + floor.h * 0.12
        val bottom = floor.bottom - floor.h * 0.12
        val tie = unit * 0.006
        context.beginPath()
        for (rail in listOf(top, bottom)) {
            context.moveTo(floor.x, rail); context.lineTo(floor.right, rail)
            var x = floor.x + tie * 2
            while (x < floor.right) {
                context.moveTo(x, rail - tie); context.lineTo(x, rail + tie)
                x += unit * 0.022
            }
        }
        context.stroke()
        val beam = floor.x + floor.w * 0.74
        val half = unit * 0.007
        rounded(Box(beam - half, top - tie, half * 2, bottom - top + tie * 2), half * 0.6)
        context.fill()
        context.stroke()
        val trolley = unit * 0.02
        val trolleyY = top + (bottom - top) * 0.3
        rounded(Box(beam - trolley / 2, trolleyY - trolley / 2, trolley, trolley), trolley * 0.2)
        context.fill()
        context.stroke()
        context.beginPath()
        context.arc(beam, trolleyY, trolley * 0.2, 0.0, 2 * PI)
        context.stroke()
    }

    /** Catwalk: open steel grating between two handrails. */
    private fun grating(floor: Box) {
        val step = unit * 0.016
        context.save()
        context.globalAlpha = 0.55
        context.beginPath()
        var x = floor.x - floor.h
        while (x < floor.right + floor.h) {
            context.moveTo(x, floor.y); context.lineTo(x + floor.h, floor.bottom)
            context.moveTo(x + floor.h, floor.y); context.lineTo(x, floor.bottom)
            x += step
        }
        context.stroke()
        context.restore()
        rails(floor)
    }

    /** Tunnel: lining ribs every few steps and a drain down the middle. */
    private fun tunnel(floor: Box) {
        val step = unit * 0.03
        context.beginPath()
        var x = floor.x + step / 2
        while (x < floor.right) {
            context.moveTo(x, floor.y); context.lineTo(x, floor.y + floor.h * 0.2)
            context.moveTo(x, floor.bottom); context.lineTo(x, floor.bottom - floor.h * 0.2)
            x += step
        }
        context.stroke()
        rails(floor)
    }

    private fun rails(floor: Box) {
        val inset = floor.h * 0.2
        context.beginPath()
        context.moveTo(floor.x, floor.y + inset); context.lineTo(floor.right, floor.y + inset)
        context.moveTo(floor.x, floor.bottom - inset); context.lineTo(floor.right, floor.bottom - inset)
        context.stroke()
    }

    /** Furnace: a crucible glowing in one corner and the channel the metal runs down. */
    private fun furnace(floor: Box) {
        val (x, y, radius) = crucible(floor)
        val glow = context.createRadialGradient(x, y, 0.0, x, y, radius * 2.6)
        glow.addColorStop(0.0, "rgba(${Plan.HEAT}, 0.34)")
        glow.addColorStop(1.0, "rgba(${Plan.HEAT}, 0)")
        context.fillStyle = glow
        context.fillRect(floor.x, floor.y, floor.w, floor.h)
        val core = context.createRadialGradient(x, y, 0.0, x, y, radius)
        core.addColorStop(0.0, "rgba(255, 205, 130, 0.8)")
        core.addColorStop(0.7, "rgba(${Plan.HEAT}, 0.6)")
        core.addColorStop(1.0, "rgba(${Plan.HEAT}, 0.25)")
        context.beginPath()
        context.arc(x, y, radius, 0.0, 2 * PI)
        context.fillStyle = core
        context.fill()
        context.strokeStyle = "rgba(${Plan.HEAT}, 0.7)"
        context.stroke()
        context.beginPath()
        context.arc(x, y, radius * 1.3, 0.0, 2 * PI)
        context.strokeStyle = Plan.FIXTURE
        context.stroke()
        context.beginPath()
        context.moveTo(x - radius * 1.3, y + radius * 0.2)
        context.lineTo(floor.x + floor.w * 0.2, y + radius * 0.2)
        context.lineTo(floor.x + floor.w * 0.2, floor.bottom)
        context.strokeStyle = "rgba(${Plan.HEAT}, 0.32)"
        context.lineWidth = max(unit * 0.005, 2.0)
        context.stroke()
    }

    /** Coolant room: two tanks and the pipes that leave them. */
    private fun coolant(floor: Box) {
        val radius = min(floor.w, floor.h) * 0.16
        val y = floor.bottom - radius * 1.5
        val first = floor.x + radius * 1.5
        val second = first + radius * 2.5
        context.strokeStyle = Plan.COOLANT
        for (x in listOf(first, second)) {
            context.beginPath()
            context.arc(x, y, radius, 0.0, 2 * PI)
            context.fill()
            context.stroke()
            context.beginPath()
            context.arc(x, y, radius * 0.35, 0.0, 2 * PI)
            context.stroke()
        }
        context.lineWidth = max(unit * 0.004, 1.5)
        context.beginPath()
        context.moveTo(first, y - radius); context.lineTo(first, floor.y + floor.h * 0.16)
        context.lineTo(floor.right, floor.y + floor.h * 0.16)
        context.moveTo(second, y - radius); context.lineTo(second, floor.y + floor.h * 0.3)
        context.lineTo(floor.right, floor.y + floor.h * 0.3)
        context.stroke()
    }

    /** Control room: a bank of consoles on each long wall, one lamp lit on each. */
    private fun consoles(floor: Box) {
        val deskW = floor.w * 0.24
        val deskH = unit * 0.016
        val gap = (floor.w - deskW * 3) / 4
        for (row in 0..1) {
            val y = if (row == 0) floor.y + gap * 0.7 else floor.bottom - gap * 0.7 - deskH
            for (column in 0..2) {
                val x = floor.x + gap + column * (deskW + gap)
                rounded(Box(x, y, deskW, deskH), deskH * 0.25)
                context.fillStyle = Plan.FIXTURE_FILL
                context.fill()
                context.stroke()
                context.beginPath()
                context.arc(x + deskW / 2, y + deskH / 2, deskH * 0.2, 0.0, 2 * PI)
                context.fillStyle = if ((row + column) % 3 == 0) Plan.HAZARD else Plan.LAMP
                context.fill()
            }
        }
    }

    /** Office: desks against the far wall behind a partition. */
    private fun desks(floor: Box) {
        val deskW = floor.w * 0.42
        val deskH = unit * 0.026
        val x = floor.right - deskW - floor.w * 0.1
        for (index in 0..2) {
            val y = floor.y + floor.h * (0.12 + index * 0.3)
            rounded(Box(x, y, deskW, deskH), deskH * 0.15)
            context.fill()
            context.stroke()
            context.beginPath()
            context.arc(x - deskH * 0.45, y + deskH / 2, deskH * 0.24, 0.0, 2 * PI)
            context.stroke()
        }
    }

    private fun polygon(x: Double, y: Double, reach: Double, corners: Int) {
        context.beginPath()
        for (corner in 0 until corners) {
            val angle = 2 * PI / corners * corner - PI / 2
            val cx = x + reach * cos(angle)
            val cy = y + reach * sin(angle)
            if (corner == 0) context.moveTo(cx, cy) else context.lineTo(cx, cy)
        }
        context.closePath()
    }

    private fun rounded(box: Box, radius: Double) {
        val r = min(radius, min(box.w, box.h) / 2)
        context.beginPath()
        context.moveTo(box.x + r, box.y)
        context.lineTo(box.right - r, box.y); context.quadraticCurveTo(box.right, box.y, box.right, box.y + r)
        context.lineTo(box.right, box.bottom - r); context.quadraticCurveTo(box.right, box.bottom, box.right - r, box.bottom)
        context.lineTo(box.x + r, box.bottom); context.quadraticCurveTo(box.x, box.bottom, box.x, box.bottom - r)
        context.lineTo(box.x, box.y + r); context.quadraticCurveTo(box.x, box.y, box.x + r, box.y)
        context.closePath()
    }
}

/** A small repeatable source of numbers in [0, 1): the same site always wears the same way. */
private class Grain(seed: Int) {
    private var state = seed.toLong() and 0x7fffffff or 1

    fun next(): Double {
        state = (state * 48_271) % 2_147_483_647
        return state / 2_147_483_647.0
    }
}
