package shotcall.ui

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.browser.document
import org.w3c.dom.BUTT
import org.w3c.dom.CanvasLineCap
import org.w3c.dom.CanvasLineJoin
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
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
    const val WALL = "#42586f"
    const val PASSAGE = "#18222e"
    const val LANE = "rgba(143, 160, 179, 0.16)"
    const val ROOM_TOP = "#25364a"
    const val ROOM_BOTTOM = "#1c2938"
    const val PAD_TOP = "#33342f"
    const val PAD_BOTTOM = "#262a2f"
    const val FIXTURE = "rgba(160, 180, 204, 0.20)"
    const val FIXTURE_FILL = "rgba(160, 180, 204, 0.07)"
    const val HAZARD = "rgba(255, 193, 69, 0.42)"
    const val HAZARD_FAINT = "rgba(255, 193, 69, 0.16)"
    const val HEAT = "255, 122, 60"
    const val COOLANT = "rgba(95, 212, 196, 0.34)"
    const val LAMP = "rgba(76, 201, 240, 0.55)"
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

    private fun render() {
        ground()
        slab(grow = 1.5, colour = Plan.SLAB_EDGE)
        slab(grow = 0.0, colour = Plan.SLAB)
        val passage = unit * 0.05
        val wall = max(unit * 0.006, 2.0)
        corridors(passage + wall * 2, Plan.WALL)
        for (zone in map.zones) {
            val outer = box(zone)
            rounded(outer, unit * 0.012)
            context.fillStyle = Plan.WALL
            context.fill()
        }
        // Drawn over the walls, a corridor opens a doorway wherever it meets a room.
        corridors(passage, Plan.PASSAGE)
        lanes()
        for (zone in map.zones) {
            val floor = box(zone).inset(wall)
            val isPad = zone.id in map.pads
            rounded(floor, unit * 0.008)
            val shade = context.createLinearGradient(0.0, floor.y, 0.0, floor.bottom)
            shade.addColorStop(0.0, if (isPad) Plan.PAD_TOP else Plan.ROOM_TOP)
            shade.addColorStop(1.0, if (isPad) Plan.PAD_BOTTOM else Plan.ROOM_BOTTOM)
            context.fillStyle = shade
            context.fill()
            context.save()
            rounded(floor, unit * 0.008)
            context.clip()
            context.lineCap = CanvasLineCap.ROUND
            context.lineJoin = CanvasLineJoin.ROUND
            context.lineWidth = max(unit * 0.0022, 1.0)
            context.strokeStyle = Plan.FIXTURE
            context.fillStyle = Plan.FIXTURE_FILL
            if (isPad) pad(floor) else furnish(zone.fitting, floor)
            context.restore()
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

    /** The concrete everything stands on: rooms and corridors, grown until they merge into one footprint. */
    private fun slab(grow: Double, colour: String) {
        val margin = unit * 0.028 + grow
        context.fillStyle = colour
        for (zone in map.zones) {
            val around = box(zone)
            rounded(Box(around.x - margin, around.y - margin, around.w + margin * 2, around.h + margin * 2), unit * 0.03)
            context.fill()
        }
        corridors(unit * 0.106 + grow * 2, colour)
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
        val radius = min(floor.w, floor.h) * 0.24
        val x = floor.right - radius * 1.25
        val y = floor.y + radius * 1.25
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
