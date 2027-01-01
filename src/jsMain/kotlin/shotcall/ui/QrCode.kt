package shotcall.ui

import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement

@JsModule("qrcode-generator")
@JsNonModule
private external fun qrcode(typeNumber: Int, errorCorrectionLevel: String): dynamic

/** Draws [text] as a QR code, black on white with the quiet zone cameras need. */
fun HTMLCanvasElement.drawQr(text: String, pixels: Int = 320) {
    val code = qrcode(0, "L")
    code.addData(text, "Byte")
    code.make()
    val modules = code.getModuleCount() as Int
    val total = modules + 8
    val scale = maxOf(2, pixels / total)
    width = total * scale
    height = total * scale
    val g = getContext("2d") as CanvasRenderingContext2D
    g.fillStyle = "#ffffff"
    g.fillRect(0.0, 0.0, width.toDouble(), height.toDouble())
    g.fillStyle = "#000000"
    for (row in 0 until modules) for (col in 0 until modules) {
        if (code.isDark(row, col) as Boolean) g.fillRect(((col + 4) * scale).toDouble(), ((row + 4) * scale).toDouble(), scale.toDouble(), scale.toDouble())
    }
    setAttribute("data-modules", modules.toString())
}
