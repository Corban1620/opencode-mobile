package ai.opencode.core.speech

/** Turns a reply's Markdown into something a speech engine can read aloud. */
object SpeechText {
    private val fencedCode = Regex("(?s)```[^\\n]*\\n?(.*?)```")
    private val image = Regex("!\\[([^\\]]*)\\]\\([^)]+\\)")
    private val link = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
    private val url = Regex("https?://\\S+")
    private val heading = Regex("(?m)^#{1,6}\\s*")
    private val blockquote = Regex("(?m)^>\\s?")
    private val listItem = Regex("(?m)^\\s*(?:[-*+]|\\d+[.)])\\s+")
    private val tableDivider = Regex("(?m)^\\|?[\\s:|-]+\\|?\\s*$")
    private val emphasis = Regex("[*_`~]{1,3}")
    private val whitespace = Regex("\\s+")

    fun forSpeech(markdown: String): String {
        var text = fencedCode.replace(markdown) { "\n" + it.groupValues[1] + "\n" }
        text = image.replace(text, "$1")
        text = link.replace(text, "$1")
        text = url.replace(text, "")
        text = heading.replace(text, "")
        text = blockquote.replace(text, "")
        text = listItem.replace(text, "")
        text = tableDivider.replace(text, "")
        text = emphasis.replace(text, "")
        text = text.replace('|', ' ').replace('\r', ' ')
        return whitespace.replace(text, " ").trim()
    }

    /** TextToSpeech truncates long utterances, so split on sentence or word boundaries. */
    fun chunks(text: String, maxLength: Int = 3_000): List<String> {
        if (text.length <= maxLength) return if (text.isEmpty()) emptyList() else listOf(text)
        val result = ArrayList<String>()
        var rest = text
        while (rest.length > maxLength) {
            val window = rest.take(maxLength)
            val boundary = maxOf(
                window.lastIndexOf(". "),
                window.lastIndexOf("! "),
                window.lastIndexOf("? "),
                window.lastIndexOf("\n"),
            )
            val cut = if (boundary >= maxLength / 2) boundary + 1 else (window.lastIndexOf(' ') + 1).takeIf { it > 0 } ?: maxLength
            result.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty()) result.add(rest)
        return result
    }
}
