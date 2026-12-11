package shotcall.content

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import shotcall.model.GameMap
import shotcall.model.ScenarioPack

class ContentError(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads map and scenario files. Unknown keys are rejected so a typo in a pack never passes silently. */
object Packs {
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }

    fun parseMap(text: String): GameMap = decode("map") { json.decodeFromString(GameMap.serializer(), text) }

    fun parsePack(text: String): ScenarioPack = decode("scenario pack") { json.decodeFromString(ScenarioPack.serializer(), text) }

    /** Parses a pack and checks it against [map]. Throws [ContentError] listing every problem found. */
    fun load(text: String, map: GameMap): ScenarioPack {
        val pack = parsePack(text)
        val problems = PackValidator.validate(pack, map)
        if (problems.isNotEmpty()) throw ContentError("Pack \"${pack.pack}\" is not valid:\n" + problems.joinToString("\n") { "- $it" })
        return pack
    }

    private inline fun <T> decode(what: String, block: () -> T): T =
        try {
            block()
        } catch (e: SerializationException) {
            throw ContentError("Could not read the $what: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw ContentError("Could not read the $what: ${e.message}", e)
        }
}
