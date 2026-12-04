package com.aura.phone.core.poster

import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterOrbConfig
import com.aura.phone.core.poster.model.PosterTypography

/**
 * Pure-Kotlin JSON codec for [ContactPoster].
 * Avoids Android SDK `org.json` host stubs while maintaining 100% compatibility
 * with previously persisted JSON records (v2/v3/v4).
 */
internal object PosterJsonCodec {

    fun encode(poster: ContactPoster): String = buildString {
        append('{')
        appendField("id", poster.id, first = true)
        poster.contactLookupKey?.let { appendField("contactLookupKey", it) }
        poster.contactId?.let { appendField("contactId", it) }
        poster.contactLookupUri?.let { appendField("contactLookupUri", it) }
        append(",\"associatedNumbers\":[")
        poster.associatedNumbers.forEachIndexed { idx, num ->
            if (idx > 0) append(',')
            append('"').append(escapeJson(num)).append('"')
        }
        append(']')
        appendField("presetId", poster.presetId)
        appendField("version", poster.version)
        appendField("nameX", poster.nameX.toDouble())
        appendField("nameY", poster.nameY.toDouble())
        appendField("contrast", poster.contrastStrength.toDouble())
        appendField("createdAtMillis", poster.createdAtMillis)
        appendField("updatedAtMillis", poster.updatedAtMillis)
        appendField("revision", poster.revision)

        append(",\"background\":{")
        when (val bg = poster.background) {
            is PosterBackground.Gradient -> {
                appendField("type", "gradient", first = true)
                appendField("top", bg.topColorHex)
                appendField("mid", bg.midColorHex)
                appendField("bottom", bg.bottomColorHex)
                appendField("horizontal", bg.horizontal)
            }
            is PosterBackground.Photo -> {
                appendField("type", "photo", first = true)
                appendField("path", bg.localFilePath)
                appendField("scale", bg.scale.toDouble())
                appendField("panX", bg.panX.toDouble())
                appendField("panY", bg.panY.toDouble())
                bg.focalX?.let { appendField("focalX", it.toDouble()) }
                bg.focalY?.let { appendField("focalY", it.toDouble()) }
                appendField("rotation", bg.rotation.toDouble())
                appendField("filterPreset", bg.filterPreset)
                appendField("scrimAlpha", bg.scrimAlpha.toDouble())
                appendField("brightness", bg.brightness.toDouble())
                appendField("photoContrast", bg.contrast.toDouble())
                appendField("saturation", bg.saturation.toDouble())
            }
            is PosterBackground.Monogram -> {
                appendField("type", "monogram", first = true)
                appendField("color", bg.backgroundColorHex)
            }
        }
        append('}')

        append(",\"typography\":{")
        appendField("fontName", poster.typography.fontName, first = true)
        appendField("weight", poster.typography.weight)
        appendField("color", poster.typography.textColorHex)
        appendField("rotationDegrees", poster.typography.rotationDegrees.toDouble())
        appendField("letterSpacingSp", poster.typography.letterSpacingSp.toDouble())
        appendField("fontSizeSp", poster.typography.fontSizeSp.toDouble())
        appendField("shadowColorHex", poster.typography.shadowColorHex)
        appendField("shadowRadius", poster.typography.shadowRadius.toDouble())
        append('}')

        append(",\"orb\":{")
        appendField("enabled", poster.orb.enabled, first = true)
        appendField("intensity", poster.orb.intensity.toDouble())
        appendField("style", poster.orb.style)
        appendField("sizeDp", poster.orb.sizeDp.toDouble())
        poster.orb.colorHex?.let { appendField("colorHex", it) }
        append('}')

        append('}')
    }

    fun decode(jsonStr: String): ContactPoster {
        val root = JsonReader(jsonStr).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Expected JSON object")

        val id = (root["id"] as? String)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing poster id")
        val contactLookupKey = (root["contactLookupKey"] as? String)?.takeIf { it.isNotBlank() }
        val contactId = (root["contactId"] as? Number)?.toLong()?.takeIf { it > 0L }
        val contactLookupUri = (root["contactLookupUri"] as? String)?.takeIf { it.isNotBlank() }
        val associatedNumbers = (root["associatedNumbers"] as? List<*>)
            ?.mapNotNull { (it as? String)?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()
        val presetId = (root["presetId"] as? String)?.takeIf { it.isNotBlank() } ?: "vice_city"
        val version = (root["version"] as? Number)?.toInt() ?: 3

        val bgMap = root["background"] as? Map<*, *>
            ?: throw IllegalArgumentException("Missing background")
        val bgType = bgMap["type"] as? String
            ?: throw IllegalArgumentException("Missing background type")

        val background: PosterBackground = when (bgType) {
            "photo" -> PosterBackground.Photo(
                localFilePath = (bgMap["path"] as? String)?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Missing photo path"),
                scale = numFloat(bgMap["scale"], 1.0f).coerceIn(1f, 4f),
                panX = numFloat(bgMap["panX"], 0.0f),
                panY = numFloat(bgMap["panY"], 0.0f),
                focalX = (bgMap["focalX"] as? Number)?.toFloat()?.coerceIn(0f, 1f),
                focalY = (bgMap["focalY"] as? Number)?.toFloat()?.coerceIn(0f, 1f),
                rotation = numFloat(bgMap["rotation"], 0.0f),
                filterPreset = (bgMap["filterPreset"] as? String)?.takeIf { it.isNotBlank() } ?: "ORIGINAL",
                scrimAlpha = numFloat(bgMap["scrimAlpha"], 0.35f).coerceIn(0f, 0.85f),
                brightness = numFloat(bgMap["brightness"], 0.0f).coerceIn(-0.35f, 0.35f),
                contrast = numFloat(bgMap["photoContrast"], 1.0f).coerceIn(0.7f, 1.45f),
                saturation = numFloat(bgMap["saturation"], 1.0f).coerceIn(0f, 1.6f)
            )
            "monogram" -> PosterBackground.Monogram(
                backgroundColorHex = (bgMap["color"] as? String)?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Missing monogram color")
            )
            else -> PosterBackground.Gradient(
                topColorHex = (bgMap["top"] as? String)?.takeIf { it.isNotBlank() } ?: "#291B49",
                midColorHex = (bgMap["mid"] as? String)?.takeIf { it.isNotBlank() } ?: "#161022",
                bottomColorHex = (bgMap["bottom"] as? String)?.takeIf { it.isNotBlank() } ?: "#09090E",
                horizontal = (bgMap["horizontal"] as? Boolean) ?: false
            )
        }

        val typoMap = root["typography"] as? Map<*, *>
        val typography = if (typoMap != null) {
            PosterTypography(
                fontName = (typoMap["fontName"] as? String)?.takeIf { it.isNotBlank() } ?: "Playfair Display",
                weight = (typoMap["weight"] as? Number)?.toInt() ?: 600,
                textColorHex = (typoMap["color"] as? String)?.takeIf { it.isNotBlank() } ?: "#F7F2F8",
                rotationDegrees = numFloat(typoMap["rotationDegrees"], 0.0f),
                letterSpacingSp = numFloat(typoMap["letterSpacingSp"], 0.0f),
                fontSizeSp = numFloat(typoMap["fontSizeSp"], 38.0f),
                shadowColorHex = (typoMap["shadowColorHex"] as? String)?.takeIf { it.isNotBlank() } ?: "#09090E",
                shadowRadius = numFloat(typoMap["shadowRadius"], 6.0f)
            )
        } else PosterTypography()

        val orbMap = root["orb"] as? Map<*, *>
        val orb = PosterOrbConfig(
            enabled = (orbMap?.get("enabled") as? Boolean) ?: false,
            intensity = numFloat(orbMap?.get("intensity"), 0.8f),
            style = (orbMap?.get("style") as? String)?.takeIf { it.isNotBlank() } ?: "atmospheric",
            sizeDp = numFloat(orbMap?.get("sizeDp"), 180.0f),
            colorHex = (orbMap?.get("colorHex") as? String)?.takeIf { it.isNotBlank() }
        )

        return ContactPoster(
            id = id,
            contactLookupKey = contactLookupKey,
            presetId = presetId,
            background = background,
            typography = typography,
            orb = orb,
            version = version,
            nameX = numFloat(root["nameX"], 0.5f).coerceIn(0f, 1f),
            nameY = numFloat(root["nameY"], 0.42f).coerceIn(0f, 1f),
            contrastStrength = numFloat(root["contrast"], 0.78f).coerceIn(0f, 1f),
            contactId = contactId,
            contactLookupUri = contactLookupUri,
            associatedNumbers = associatedNumbers,
            createdAtMillis = (root["createdAtMillis"] as? Number)?.toLong() ?: 0L,
            updatedAtMillis = (root["updatedAtMillis"] as? Number)?.toLong() ?: 0L,
            revision = (root["revision"] as? Number)?.toLong() ?: 1L
        )
    }

    private fun numFloat(raw: Any?, fallback: Float): Float =
        (raw as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: fallback

    private fun StringBuilder.appendField(key: String, value: String, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(escapeJson(key)).append("\":\"").append(escapeJson(value)).append('"')
    }

    private fun StringBuilder.appendField(key: String, value: Number, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(escapeJson(key)).append("\":").append(value)
    }

    private fun StringBuilder.appendField(key: String, value: Boolean, first: Boolean = false) {
        if (!first) append(',')
        append('"').append(escapeJson(key)).append("\":").append(value)
    }

    private fun escapeJson(raw: String): String = buildString(raw.length + 8) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    private class JsonReader(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                map[key] = parseValue()
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected '\"' at $pos")
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < src.length && src[pos] in "0123456789-+.eE") pos++
            val token = src.substring(start, pos)
            return token.toLongOrNull() ?: token.toDouble()
        }

        private fun parseBoolean(): Boolean = when {
            src.startsWith("true", pos) -> {
                pos += 4
                true
            }
            src.startsWith("false", pos) -> {
                pos += 5
                false
            }
            else -> throw IllegalArgumentException("Invalid boolean at $pos")
        }

        private fun parseNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null at $pos")
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
