package shotcall

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import shotcall.content.ContentError
import shotcall.content.Library
import shotcall.ui.App
import shotcall.ui.add

fun main() {
    val root = document.getElementById("app") as? HTMLElement ?: return
    try {
        App(root, Library.map, Library.scenarios).start()
    } catch (error: ContentError) {
        // Only reachable with a broken build; say so plainly instead of showing an empty page.
        root.add("div", "fatal") {
            add("h1", text = "Shotcall could not start")
            add("pre", text = error.message)
        }
    }
}
