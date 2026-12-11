package shotcall.ui

import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement

/** Creates an element. Text always goes through textContent, never through markup. */
fun el(tag: String, classes: String = "", text: String? = null, build: HTMLElement.() -> Unit = {}): HTMLElement {
    val element = document.createElement(tag) as HTMLElement
    if (classes.isNotEmpty()) element.className = classes
    if (text != null) element.textContent = text
    element.build()
    return element
}

fun HTMLElement.add(tag: String, classes: String = "", text: String? = null, build: HTMLElement.() -> Unit = {}): HTMLElement =
    el(tag, classes, text, build).also { appendChild(it) }

fun HTMLElement.button(classes: String, label: String? = null, onPress: () -> Unit, build: HTMLButtonElement.() -> Unit = {}): HTMLButtonElement {
    val button = document.createElement("button") as HTMLButtonElement
    button.type = "button"
    button.className = classes
    if (label != null) button.textContent = label
    button.addEventListener("click", { onPress() })
    button.build()
    appendChild(button)
    return button
}

fun HTMLElement.clear() {
    while (firstChild != null) removeChild(firstChild!!)
}

fun HTMLElement.toggle(name: String, on: Boolean) {
    if (on) classList.add(name) else classList.remove(name)
}

/** 12345 becomes "12,345". */
fun Int.grouped(): String {
    val digits = kotlin.math.abs(this).toString().reversed().chunked(3).joinToString(",").reversed()
    return if (this < 0) "-$digits" else digits
}

/** 9 seconds becomes "0:09". */
fun clock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
