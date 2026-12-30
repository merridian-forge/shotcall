package shotcall.ui

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.browser.window
import org.w3c.dom.BOTTOM
import org.w3c.dom.CENTER
import org.w3c.dom.CanvasLineCap
import org.w3c.dom.CanvasLineJoin
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.CanvasTextAlign
import org.w3c.dom.CanvasTextBaseline
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.LEFT
import org.w3c.dom.MIDDLE
import org.w3c.dom.ROUND
import shotcall.model.Fitting
import shotcall.model.GameMap
import shotcall.model.Marker
import shotcall.model.Move
import shotcall.model.RelayState
import shotcall.model.Scenario
import shotcall.model.Side
import shotcall.model.Zone

/** Colours of the map. They mirror the tokens in styles.css; a canvas cannot read them cheaply every frame. */
private object Ink {
    const val FLOOR = "#0a0f15"
    const val LABEL = "#9fb0c3"
    const val US_LIGHT = "#a5e6fa"
    const val THEM_LIGHT = "#ffb39f"
    const val SHADOW = "rgba(0, 0, 0, 0.55)"
    const val US = "#4cc9f0"
    const val THEM = "#ff7a59"
    const val RELAY = "#ffc145"
    const val HURT = "#ff5d73"
    const val OUTLINE = "#0b1016"
    const val TEXT = "#e9eef4"
}

/** How long a walk takes to draw. The shortest reveal lasts 1.6 s: the seconds stay readable for the rest of it. */
private const val WALK_MS = 900.0
private const val HOLD_MS = 450.0

/** Draws one situation on a canvas: the floor plan of the map, both teams and the relay. */
class MapView(
    private val canvas: HTMLCanvasElement,
    private val map: GameMap,
    private val reducedMotion: Boolean,
    private val compactTimedLabels: Boolean = false,
) {
    private val context = canvas.getContext("2d") as CanvasRenderingContext2D
    private val plan = FloorPlan(map)
    private var width = 0.0
    private var height = 0.0
    private var ratio = 1.0
    private var compactKey = ""
    private var compactLabels = emptyList<CompactLabel>()
    private var compactObjective: RelayLabel? = null

    /**
     * Draws [scenario] at animation time [timeMs]. Safe to call every frame.
     * [playedMs] is how long the right call has been playing out, or null while the players still decide.
     */
    fun draw(scenario: Scenario?, timeMs: Double, playedMs: Double? = null) {
        fit()
        if (width <= 0 || height <= 0) return
        plan.paint(context, width, height, ratio)
        ambience(timeMs)
        if (scenario != null) map.zones.forEach { presence(scenario, it) }
        if (useCompactLabels) {
            paintCompactLabels(scenario)
        } else {
            map.zones.forEach(::name)
            walkingTimes()
        }
        if (scenario != null) {
            relay(scenario, timeMs)
            if (playedMs != null) scenario.play.filter { it.holds }.forEach { hold(it, playedMs) }
            map.zones.forEach { occupants(scenario, it) }
            if (playedMs != null) scenario.play.filterNot { it.holds }.forEach { walk(it, playedMs) }
        }
    }

    /** Keeps the drawing buffer in step with the element size and the pixel density of the screen. */
    private fun fit() {
        ratio = window.devicePixelRatio.coerceIn(1.0, 3.0)
        val cssWidth = canvas.clientWidth.toDouble()
        val cssHeight = canvas.clientHeight.toDouble()
        val pixelWidth = ceil(cssWidth * ratio).toInt()
        val pixelHeight = ceil(cssHeight * ratio).toInt()
        if (canvas.width != pixelWidth || canvas.height != pixelHeight) {
            canvas.width = pixelWidth
            canvas.height = pixelHeight
        }
        context.setTransform(ratio, 0.0, 0.0, ratio, 0.0, 0.0)
        width = cssWidth
        height = cssHeight
    }

    private fun px(x: Double) = x / 100 * width
    private fun py(y: Double) = y / 100 * height
    private val unit: Double get() = min(width, height)

    /** Seconds needed to walk each corridor, written where it leaves the zones. Most calls come down to these. */
    private fun walkingTimes() {
        val size = (unit * 0.026).coerceAtLeast(10.0)
        context.font = "600 ${size}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.textAlign = CanvasTextAlign.CENTER
        context.textBaseline = CanvasTextBaseline.MIDDLE
        for (path in map.paths) {
            val from = map.zone(path.from) ?: continue
            val to = map.zone(path.to) ?: continue
            val (x, y) = openMiddle(from, to)
            val label = "${path.seconds} s"
            val half = context.measureText(label).width / 2 + size * 0.35
            rounded(x - half, y - size * 0.7, half * 2, size * 1.4, size * 0.3)
            context.fillStyle = Ink.FLOOR
            context.fill()
            context.lineWidth = 1.0
            context.strokeStyle = "rgba(143, 160, 179, 0.28)"
            context.stroke()
            context.fillStyle = Ink.TEXT
            context.fillText(label, x, y + size * 0.05)
        }
    }

    private data class CompactLabel(
        val text: String,
        val colour: String,
        val x: Double,
        val y: Double,
        val halfWidth: Double,
        val halfHeight: Double,
        val badge: Boolean,
        val anchorX: Double = x,
        val anchorY: Double = y,
    )

    /** Keep every room and corridor value on-screen without reducing the 10 px label size. */
    private val useCompactLabels get() = compactTimedLabels && width in 180.0..360.0 && height in 60.0..165.0

    private data class RelayLabel(val text: String, val x: Double, val y: Double, val textWidth: Double)

    private fun compactRelayLabel(text: String, markerX: Double, markerY: Double, size: Double): RelayLabel {
        context.save()
        context.font = "700 10px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        val textWidth = context.measureText(text).width
        context.restore()
        val onRight = markerX + size * 1.5
        val onLeft = markerX - size * 1.5 - textWidth
        val x = (if (onRight + textWidth < width - 2) onRight else onLeft)
            .coerceIn(1.0, (width - textWidth - 1).coerceAtLeast(1.0))
        return RelayLabel(text, x, markerY.coerceIn(6.0, height - 6.0), textWidth)
    }

    private fun paintCompactLabels(scenario: Scenario?) {
        context.save()
        context.font = "600 10px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.textAlign = CanvasTextAlign.CENTER
        context.textBaseline = CanvasTextBaseline.MIDDLE
        val objective = scenario?.relay
        val key = "$width $height ${context.measureText("CONTROL ROOM 9 s").width} ${objective?.state} ${objective?.zone}"
        if (key != compactKey) {
            compactKey = key
            compactObjective = null
            val wanted = mutableListOf<CompactLabel>()
            fun add(text: String, colour: String, x: Double, y: Double, badge: Boolean) {
                val half = context.measureText(text).width * 0.5
                wanted += CompactLabel(text, colour, if (badge) x else x + half, y,
                    half + if (badge) 3.2 else 1.1, if (badge) 6.5 else 5.0, badge)
            }
            map.zones.forEach { zone ->
                add(zone.name.uppercase(), if (zone.id in map.pads) Ink.RELAY else Ink.LABEL,
                    px(zone.x - zone.w / 2), py(zone.y - zone.h / 2) - unit * (WALL_RISE + 0.014) - 5, false)
            }
            for (path in map.paths) {
                val from = map.zone(path.from) ?: continue
                val to = map.zone(path.to) ?: continue
                val (x, y) = openMiddle(from, to)
                add("${path.seconds} s", Ink.TEXT, x, y, true)
            }
            val placed = mutableListOf<CompactLabel>()
            val zone = objective?.zone?.let(map::zone)
            if (zone != null && objective.state != RelayState.CARRIED) {
                val armed = objective.state == RelayState.ARMED
                val size = unit * 0.026
                val markerX = px(zone.x)
                val markerY = py(zone.y - zone.h / 2) + size * if (armed) 1.7 else 1.6
                val tag = compactRelayLabel(if (armed) "ARMED" else "RELAY", markerX, markerY, size)
                compactObjective = tag
                val markerRadius = size * (if (armed) 3.0 else 1.0) + 1
                placed += CompactLabel("", "", markerX, markerY, markerRadius, markerRadius, false)
                placed += CompactLabel("", "", tag.x + tag.textWidth / 2, tag.y, tag.textWidth / 2 + 1, 5.2, false)
            }
            val firstVisible = placed.size
            val offsets = intArrayOf(0, -4, 4, -8, 8, -12, 12, -16, 16)
            for (label in wanted) {
                var best: CompactLabel? = null
                var bestCost = Double.POSITIVE_INFINITY
                for (dx in offsets) for (dy in offsets) {
                    val marginX = min(label.halfWidth + 1, width / 2)
                    val marginY = min(label.halfHeight + 1, height / 2)
                    val x = (label.x + dx).coerceIn(marginX, width - marginX)
                    val y = (label.y + dy).coerceIn(marginY, height - marginY)
                    var collision = 0.0
                    for (other in placed) {
                        val overlapX = (label.halfWidth + other.halfWidth + 0.5 - kotlin.math.abs(x - other.x)).coerceAtLeast(0.0)
                        val overlapY = (label.halfHeight + other.halfHeight + 0.5 - kotlin.math.abs(y - other.y)).coerceAtLeast(0.0)
                        collision += overlapX * overlapY
                    }
                    val cost = collision * 35 + (x - label.x) * (x - label.x) + 1.2 * (y - label.y) * (y - label.y)
                    if (cost < bestCost) {
                        bestCost = cost
                        best = label.copy(x = x, y = y)
                    }
                }
                best?.let(placed::add)
            }
            compactLabels = placed.drop(firstVisible)
        }
        // Preserve the corridor anchor when the compact layout nudges a travel value.
        context.strokeStyle = "rgba(185, 201, 216, 0.62)"
        context.lineWidth = 1.0
        for (label in compactLabels) {
            if (!label.badge || hypot(label.x - label.anchorX, label.y - label.anchorY) <= 5.0) continue
            context.beginPath()
            context.moveTo(label.anchorX, label.anchorY)
            context.lineTo(label.x, label.y)
            context.stroke()
        }
        for (label in compactLabels) {
            if (label.badge) {
                rounded(label.x - label.halfWidth, label.y - label.halfHeight,
                    label.halfWidth * 2, label.halfHeight * 2, 3.0)
                context.fillStyle = Ink.FLOOR
                context.fill()
                context.lineWidth = 1.0
                context.strokeStyle = "rgba(143, 160, 179, 0.28)"
                context.stroke()
            } else {
                context.strokeStyle = Ink.FLOOR
                context.lineWidth = 2.0
                context.strokeText(label.text, label.x, label.y)
            }
            context.fillStyle = label.colour
            context.fillText(label.text, label.x, label.y)
        }
        context.restore()
    }

    /** Middle of the part of a corridor that is not covered by the two zones it joins. */
    private fun openMiddle(from: Zone, to: Zone): Pair<Double, Double> {
        val ax = px(from.x); val ay = py(from.y)
        val bx = px(to.x); val by = py(to.y)
        val leave = exit(ax, ay, bx, by, px(from.w) / 2, py(from.h) / 2)
        val enter = 1 - exit(bx, by, ax, ay, px(to.w) / 2, py(to.h) / 2)
        val middle = if (enter > leave) (leave + enter) / 2 else 0.5
        return (ax + (bx - ax) * middle) to (ay + (by - ay) * middle)
    }

    /** Share of the segment from (ax, ay) to (bx, by) that lies inside a box centred on its start. */
    private fun exit(ax: Double, ay: Double, bx: Double, by: Double, halfWidth: Double, halfHeight: Double): Double {
        val dx = kotlin.math.abs(bx - ax)
        val dy = kotlin.math.abs(by - ay)
        val alongX = if (dx > 0) halfWidth / dx else Double.MAX_VALUE
        val alongY = if (dy > 0) halfHeight / dy else Double.MAX_VALUE
        return min(min(alongX, alongY), 1.0)
    }

    private fun box(zone: Zone) = Box(px(zone.x - zone.w / 2), py(zone.y - zone.h / 2), px(zone.w), py(zone.h))

    /** What moves in the building whatever the round is doing: the furnace, the beacons of the pads, a slow sweep. */
    private fun ambience(timeMs: Double) {
        val seconds = if (reducedMotion) 0.0 else timeMs / 1_000
        context.save()
        context.globalCompositeOperation = "lighter"
        for (zone in map.zones) {
            val room = box(zone)
            if (zone.fitting == Fitting.FURNACE) {
                val (x, y, radius) = crucible(room)
                // Two slow waves and a fast one never line up, which reads as fire rather than as a pulse.
                val flicker = 0.5 + 0.22 * sin(seconds * 2.3) + 0.16 * sin(seconds * 5.9 + 1.3) + 0.12 * sin(seconds * 13.1)
                val glow = context.createRadialGradient(x, y, 0.0, x, y, radius * 4.2)
                glow.addColorStop(0.0, "rgba(255, 140, 60, ${0.16 + 0.14 * flicker})")
                glow.addColorStop(1.0, "rgba(255, 120, 40, 0)")
                context.fillStyle = glow
                context.fillRect(x - radius * 4.2, y - radius * 4.2, radius * 8.4, radius * 8.4)
                if (!reducedMotion) {
                    context.fillStyle = "rgba(255, 190, 110, 0.9)"
                    for (ember in 0 until 5) {
                        val life = (seconds * 0.45 + ember * 0.2) % 1.0
                        val drift = sin(ember * 2.4 + seconds * 1.7) * radius * 0.5
                        context.globalAlpha = (1 - life) * 0.8
                        context.beginPath()
                        context.arc(x + drift, y - life * radius * 2.6, max(radius * 0.07, 1.0), 0.0, 2 * PI)
                        context.fill()
                    }
                    context.globalAlpha = 1.0
                }
            }
            if (zone.id in map.pads) {
                val inset = unit * 0.014
                val corners = listOf(
                    room.x + inset to room.y + inset, room.right - inset to room.bottom - inset,
                    room.right - inset to room.y + inset, room.x + inset to room.bottom - inset,
                )
                corners.forEachIndexed { index, (x, y) ->
                    // The two diagonals take turns.
                    val lit = if (reducedMotion) 0.6 else 0.5 + 0.5 * sin(seconds * 3.2 + if (index < 2) 0.0 else PI)
                    val reach = unit * 0.02
                    val halo = context.createRadialGradient(x, y, 0.0, x, y, reach)
                    halo.addColorStop(0.0, "rgba(255, 193, 69, ${0.25 + 0.6 * lit})")
                    halo.addColorStop(1.0, "rgba(255, 193, 69, 0)")
                    context.fillStyle = halo
                    context.fillRect(x - reach, y - reach, reach * 2, reach * 2)
                }
            }
        }
        if (!reducedMotion) {
            // A band of light crossing the display, as on a radar screen.
            val band = unit * 0.5
            val x = (seconds / 9.0 % 1.0) * (width + band * 2) - band
            val sweep = context.createLinearGradient(x - band, 0.0, x + band * 0.25, 0.0)
            sweep.addColorStop(0.0, "rgba(120, 190, 255, 0)")
            sweep.addColorStop(0.8, "rgba(120, 190, 255, 0.06)")
            sweep.addColorStop(1.0, "rgba(120, 190, 255, 0)")
            context.fillStyle = sweep
            context.fillRect(x - band, 0.0, band * 1.25, height)
        }
        context.restore()
    }

    /** Washes a room in the colour of whoever stands in it: ours, theirs, or both when it is contested. */
    private fun presence(scenario: Scenario, zone: Zone) {
        val ours = scenario.us.any { it.zone == zone.id }
        val theirs = scenario.them.any { it.zone == zone.id && it.seen }
        if (!ours && !theirs) return
        val room = box(zone)
        context.save()
        context.beginPath()
        context.rect(room.x, room.y, room.w, room.h)
        context.clip()
        val reach = max(room.w, room.h) * 0.75
        fun wash(rgb: String, x: Double) {
            val light = context.createRadialGradient(x, room.centreY, 0.0, x, room.centreY, reach)
            light.addColorStop(0.0, "rgba($rgb, 0.30)")
            light.addColorStop(1.0, "rgba($rgb, 0.04)")
            context.fillStyle = light
            context.fillRect(room.x, room.y, room.w, room.h)
        }
        when {
            ours && theirs -> {
                wash("76, 201, 240", room.x + room.w * 0.25)
                wash("255, 122, 89", room.x + room.w * 0.75)
            }
            ours -> wash("76, 201, 240", room.centreX)
            else -> wash("255, 122, 89", room.centreX)
        }
        context.restore()
    }

    /** The name of a zone, above its top left corner. Text is drawn every frame: the web font may arrive late. */
    private fun name(zone: Zone) {
        val isPad = zone.id in map.pads
        context.fillStyle = if (isPad) Ink.RELAY else Ink.LABEL
        context.font = "600 ${(unit * 0.03).coerceAtLeast(10.0)}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.textAlign = CanvasTextAlign.LEFT
        context.textBaseline = CanvasTextBaseline.BOTTOM
        context.fillText(zone.name.uppercase(), px(zone.x - zone.w / 2), py(zone.y - zone.h / 2) - unit * (WALL_RISE + 0.014))
    }

    private fun relay(scenario: Scenario, timeMs: Double) {
        val zone = scenario.relay.zone?.let(map::zone) ?: return
        val size = unit * 0.026
        when (scenario.relay.state) {
            RelayState.CARRIED -> Unit // drawn on its carrier, see occupants
            RelayState.DROPPED -> {
                val y = py(zone.y - zone.h / 2) + size * 1.6
                hexagon(px(zone.x), y, size, filled = true)
                relayTag("RELAY", px(zone.x), y, size)
            }
            RelayState.ARMED -> {
                val x = px(zone.x)
                val y = py(zone.y - zone.h / 2) + size * 1.7
                val beat = if (reducedMotion) 0.5 else (timeMs % 1_000) / 1_000
                context.strokeStyle = Ink.RELAY
                context.lineWidth = 2.0
                for (ring in 0..1) {
                    val phase = (beat + ring * 0.5) % 1.0
                    context.globalAlpha = (1 - phase) * 0.7
                    context.beginPath()
                    context.arc(x, y, size * (1.2 + phase * 1.8), 0.0, 2 * PI)
                    context.stroke()
                }
                context.globalAlpha = 1.0
                hexagon(x, y, size, filled = true)
                relayTag("ARMED", x, y, size)
            }
        }
    }

    private fun occupants(scenario: Scenario, zone: Zone) {
        val ours = scenario.us.filter { it.zone == zone.id }
        val theirs = scenario.them.filter { it.zone == zone.id }
        val count = ours.size + theirs.size
        if (count == 0) return

        val radius = unit * 0.029
        val zoneWidth = px(zone.w)
        val zoneHeight = py(zone.h)
        // A full team fits on one line of a lane when the players overlap a little, like stacked chips.
        val tightest = ((zoneWidth - radius) / (radius * 1.8)).toInt().coerceAtLeast(1)
        val step = if (count <= tightest) min(radius * 2.6, (zoneWidth - radius) / count) else radius * 2.6
        val perRow = ((zoneWidth - radius) / step + 0.001).toInt().coerceIn(1, count)
        val rows = ceil(count / perRow.toDouble()).toInt()
        val relayHere = scenario.relay.zone == zone.id && scenario.relay.state != RelayState.CARRIED
        val centreY = py(zone.y) + if (relayHere) zoneHeight * 0.14 else 0.0
        val carrierIsOurs = scenario.side == Side.ATTACK
        val carriedHere = scenario.relay.state == RelayState.CARRIED && scenario.relay.zone == zone.id
        var carrierDrawn = false

        (ours.map { it to true } + theirs.map { it to false }).forEachIndexed { index, (marker, mine) ->
            val row = index / perRow
            val inRow = if (row == rows - 1) count - row * perRow else perRow
            val x = px(zone.x) + (index % perRow - (inRow - 1) / 2.0) * step
            val y = centreY + (row - (rows - 1) / 2.0) * step
            if (mine) own(x, y, radius, marker) else opponent(x, y, radius, marker)
            if (carriedHere && !carrierDrawn && mine == carrierIsOurs && (mine || marker.seen || scenario.relayLastSeen)) {
                hexagon(x + radius * 0.95, y - radius * 0.95, radius * 0.62, filled = !scenario.relayLastSeen)
                carrierDrawn = true
            }
        }
    }

    /** A ring around a zone our players keep: it closes in once, then stays. */
    private fun hold(move: Move, playedMs: Double) {
        val zone = map.zone(move.from) ?: return
        val settled = if (reducedMotion) 1.0 else ease(playedMs / HOLD_MS)
        val margin = unit * (0.012 + 0.03 * (1 - settled))
        val w = px(zone.w) + margin * 2
        val h = py(zone.h) + margin * 2
        rounded(px(zone.x) - w / 2, py(zone.y) - h / 2, w, h, unit * 0.022)
        context.globalAlpha = settled
        context.lineWidth = unit * 0.008
        context.strokeStyle = Ink.US
        glowing(Ink.US) { context.stroke() }
        context.globalAlpha = 1.0
    }

    /** The way our players take, drawn as it is walked, with the seconds it costs at the far end. */
    private fun walk(move: Move, playedMs: Double) {
        val route = map.route(move) ?: return
        val zones = route.zones.mapNotNull { map.zone(it) }
        if (zones.size < 2) return
        // The walk leaves the first zone at its edge and stops at the edge of the last one,
        // so it never runs over the players and the relay drawn in either.
        val points = zones.map { px(it.x) to py(it.y) }.toMutableList()
        points[0] = edge(zones[0], points[0], points[1])
        points[points.lastIndex] = edge(zones.last(), points.last(), points[points.lastIndex - 1])
        val lengths = points.zipWithNext { a, b -> hypot(b.first - a.first, b.second - a.second) }
        val walked = lengths.sum() * if (reducedMotion) 1.0 else ease(playedMs / WALK_MS)

        context.strokeStyle = Ink.US
        context.lineWidth = unit * 0.014
        context.lineCap = CanvasLineCap.ROUND
        context.lineJoin = CanvasLineJoin.ROUND
        context.beginPath()
        context.moveTo(points[0].first, points[0].second)
        var left = walked
        var headX = points[0].first
        var headY = points[0].second
        var heading = 0.0
        for ((index, length) in lengths.withIndex()) {
            if (length <= 0.0) continue
            val (ax, ay) = points[index]
            val (bx, by) = points[index + 1]
            val share = (left / length).coerceIn(0.0, 1.0)
            headX = ax + (bx - ax) * share
            headY = ay + (by - ay) * share
            heading = atan2(by - ay, bx - ax)
            context.lineTo(headX, headY)
            left -= length
            if (left <= 0.0) break
        }
        glowing(Ink.US) { context.stroke() }

        // The head of the arrow travels with the walk; its tip is where the walk has got to.
        val size = unit * 0.024
        val centreX = headX - cos(heading) * size
        val centreY = headY - sin(heading) * size
        context.beginPath()
        context.moveTo(headX, headY)
        context.lineTo(centreX + cos(heading + 2.5) * size, centreY + sin(heading + 2.5) * size)
        context.lineTo(centreX + cos(heading - 2.5) * size, centreY + sin(heading - 2.5) * size)
        context.closePath()
        context.fillStyle = Ink.US
        context.fill()
        context.lineWidth = 2.0
        context.strokeStyle = Ink.OUTLINE
        context.stroke()

        if (walked >= lengths.sum()) {
            // Beside the head rather than on it: on the upper side of the way, or to its right when it runs straight up or down.
            var sideX = sin(heading)
            var sideY = -cos(heading)
            if (sideY > 0.0 || (sideY == 0.0 && sideX < 0.0)) {
                sideX = -sideX
                sideY = -sideY
            }
            seconds(route.seconds, centreX + sideX * size * 1.9, centreY + sideY * size * 1.9)
        }
    }

    /** Where the segment from the centre of [zone] towards [towards] crosses the zone's edge. */
    private fun edge(zone: Zone, centre: Pair<Double, Double>, towards: Pair<Double, Double>): Pair<Double, Double> {
        val share = exit(centre.first, centre.second, towards.first, towards.second, px(zone.w) / 2, py(zone.h) / 2)
        return (centre.first + (towards.first - centre.first) * share) to (centre.second + (towards.second - centre.second) * share)
    }

    private fun seconds(value: Int, x: Double, y: Double) {
        val text = "$value s"
        context.font = "700 ${(unit * 0.03).coerceAtLeast(11.0)}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.textAlign = CanvasTextAlign.CENTER
        context.textBaseline = CanvasTextBaseline.MIDDLE
        val w = context.measureText(text).width + unit * 0.024
        val h = unit * 0.042
        rounded(x - w / 2, y - h / 2, w, h, h / 2)
        context.fillStyle = Ink.OUTLINE
        context.fill()
        context.fillStyle = Ink.US
        context.fillText(text, x, y)
    }

    /** Starts fast and settles: 0 at 0, 1 from 1 on. */
    private fun ease(t: Double): Double {
        val x = t.coerceIn(0.0, 1.0)
        return 1 - (1 - x) * (1 - x) * (1 - x)
    }

    private fun own(x: Double, y: Double, radius: Double, marker: Marker) {
        context.beginPath()
        context.arc(x, y, radius, 0.0, 2 * PI)
        context.fillStyle = lit(x, y, radius, Ink.US_LIGHT, Ink.US)
        raised { context.fill() }
        context.lineWidth = 2.0
        context.strokeStyle = Ink.OUTLINE
        context.stroke()
        context.beginPath()
        context.arc(x, y, radius * 0.42, 0.0, 2 * PI)
        context.fillStyle = Ink.OUTLINE
        context.globalAlpha = 0.5
        context.fill()
        context.globalAlpha = 1.0
        if (marker.low) health(x, y, radius)
    }

    private fun opponent(x: Double, y: Double, radius: Double, marker: Marker) {
        val reach = radius * 1.18
        context.beginPath()
        context.moveTo(x, y - reach); context.lineTo(x + reach, y); context.lineTo(x, y + reach); context.lineTo(x - reach, y)
        context.closePath()
        context.lineWidth = 2.0
        if (marker.seen) {
            context.fillStyle = lit(x, y, reach, Ink.THEM_LIGHT, Ink.THEM)
            raised { context.fill() }
            context.strokeStyle = Ink.OUTLINE
            context.stroke()
        } else {
            // A last known position: outline only, with a question mark.
            context.fillStyle = Ink.FLOOR
            context.fill()
            context.setLineDash(arrayOf(radius * 0.4, radius * 0.3))
            context.strokeStyle = Ink.THEM
            context.stroke()
            context.setLineDash(emptyArray())
            context.fillStyle = Ink.THEM
            context.font = "700 ${radius * 1.3}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
            context.textAlign = CanvasTextAlign.CENTER
            context.textBaseline = CanvasTextBaseline.MIDDLE
            context.fillText("?", x, y + radius * 0.08)
        }
        if (marker.low) health(x, y, radius)
    }

    /** A fill that is lighter towards the top left, as if lit from there. */
    private fun lit(x: Double, y: Double, radius: Double, light: String, base: String): dynamic {
        val fill = context.createRadialGradient(x - radius * 0.4, y - radius * 0.45, radius * 0.1, x, y, radius * 1.1)
        fill.addColorStop(0.0, light)
        fill.addColorStop(0.75, base)
        return fill
    }

    /** Runs [paint] with a soft shadow underneath, so a piece reads as standing on the floor. */
    private inline fun raised(paint: () -> Unit) {
        context.shadowColor = Ink.SHADOW
        context.shadowBlur = unit * 0.012
        context.shadowOffsetY = unit * 0.004
        paint()
        context.shadowColor = "transparent"
        context.shadowBlur = 0.0
        context.shadowOffsetY = 0.0
    }

    /** Runs [paint] with a halo of [colour] around whatever it draws. */
    private inline fun glowing(colour: String, paint: () -> Unit) {
        context.shadowColor = colour
        context.shadowBlur = unit * 0.02
        paint()
        context.shadowColor = "transparent"
        context.shadowBlur = 0.0
    }

    /** A nearly empty health bar under a badly hurt player. */
    private fun health(x: Double, y: Double, radius: Double) {
        val w = radius * 2.2
        val h = radius * 0.36
        val top = y + radius * 1.45
        context.fillStyle = Ink.OUTLINE
        context.fillRect(x - w / 2 - 1, top - 1, w + 2, h + 2)
        context.fillStyle = Ink.HURT
        context.fillRect(x - w / 2, top, w * 0.25, h)
    }

    private fun hexagon(x: Double, y: Double, size: Double, filled: Boolean) {
        context.beginPath()
        for (corner in 0 until 6) {
            val angle = PI / 3 * corner - PI / 2
            val cx = x + size * cos(angle)
            val cy = y + size * sin(angle)
            if (corner == 0) context.moveTo(cx, cy) else context.lineTo(cx, cy)
        }
        context.closePath()
        if (filled) {
            context.fillStyle = Ink.RELAY
            glowing(Ink.RELAY) { context.fill() }
            context.lineWidth = 2.0
            context.strokeStyle = Ink.OUTLINE
            context.stroke()
        } else {
            // Same map convention as a last-known opponent: unfilled, dashed outline.
            context.fillStyle = Ink.FLOOR
            context.fill()
            context.lineWidth = 1.5
            context.setLineDash(arrayOf(size * 0.6, size * 0.35))
            context.strokeStyle = Ink.RELAY
            context.stroke()
            context.setLineDash(emptyArray())
        }
    }

    private fun relayTag(text: String, x: Double, y: Double, size: Double) {
        if (useCompactLabels) {
            val label = compactObjective ?: compactRelayLabel(text, x, y, size)
            tag(text, label.x, label.y)
        } else tag(text, x + size * 1.5, y)
    }

    private fun tag(text: String, x: Double, y: Double) {
        context.fillStyle = Ink.RELAY
        context.font = "700 ${(unit * 0.028).coerceAtLeast(10.0)}px 'Barlow Condensed', 'Arial Narrow', sans-serif"
        context.textAlign = CanvasTextAlign.LEFT
        context.textBaseline = CanvasTextBaseline.MIDDLE
        context.fillText(text, x, y)
    }

    private fun rounded(x: Double, y: Double, w: Double, h: Double, r: Double) {
        context.beginPath()
        context.moveTo(x + r, y)
        context.lineTo(x + w - r, y); context.quadraticCurveTo(x + w, y, x + w, y + r)
        context.lineTo(x + w, y + h - r); context.quadraticCurveTo(x + w, y + h, x + w - r, y + h)
        context.lineTo(x + r, y + h); context.quadraticCurveTo(x, y + h, x, y + h - r)
        context.lineTo(x, y + r); context.quadraticCurveTo(x, y, x + r, y)
        context.closePath()
    }
}
