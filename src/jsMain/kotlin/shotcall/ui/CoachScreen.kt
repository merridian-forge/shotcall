package shotcall.ui

import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/** A cold-start preview of the same optional coach used on results; never starts or signs a run. */
internal class CoachScreen(private val app: App) : Screen {
    private val idle = IdleExit(app)
    private lateinit var heading: HTMLElement

    override val element: HTMLElement = el("main", "coach") {
        add("header", "coach-header") {
            add("div", "coach-topline") {
                add("p", "eyebrow", "Untimed · Unscored")
                button("ghost", "Front page", onPress = app::leaveCoach)
            }
            heading = add("h1", "coach-heading", "Clock Flip") { tabIndex = -1 }
        }
        clockFlip(app, emptyList(), standalone = true)
        add("nav", "coach-actions") {
            setAttribute("aria-label", "After the practice drill")
            button("primary", "Play solo", onPress = { app.play(1) })
        }
    }

    init { idle.rest() }

    fun focus() = heading.focus()

    override fun onKey(event: KeyboardEvent): Boolean = when (event.code) {
        "Escape" -> {
            app.leaveCoach()
            true
        }
        else -> utilityKey(app, event.code)
    }

    override fun onActivity() = idle.rest()
    override fun dispose() = idle.stop()
}
