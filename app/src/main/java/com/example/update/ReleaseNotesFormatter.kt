package com.example.update

/**
 * Formatted, human-readable GitHub release notes ready for Jetpack Compose rendering:
 * removes noisy Markdown tokens (`###`, `**`, backticks) and extracts raw URLs / compare links
 * into compact clickable link chips.
 */
data class FormattedReleaseLink(
    val label: String,
    val url: String,
    val isFullChangelog: Boolean = false
)

data class FormattedReleaseNotes(
    val cleanText: String,
    val links: List<FormattedReleaseLink>
)

object ReleaseNotesFormatter {

    private val fullChangelogLineRegex = Regex(
        pattern = """^\s*(?:[*_]{1,2})?\s*full\s+changelog\s*(?:[*_]{1,2})?\s*:?\s*(https?://\S+)\s*$""",
        option = RegexOption.IGNORE_CASE
    )
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""")
    private val rawUrlRegex = Regex("""https?://[^\s)>]+""")
    private val headingPrefixRegex = Regex("""^\s{0,3}#{1,6}\s+""")
    private val bulletPrefixRegex = Regex("""^\s*[-*+]\s+""")
    private val boldDoubleAsteriskRegex = Regex("""\*\*(.+?)\*\*""")
    private val boldDoubleUnderscoreRegex = Regex("""__(.+?)__""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val trailingPunctuationRegex = Regex("""[.,;:!?]+$""")

    fun format(rawNotes: String): FormattedReleaseNotes {
        if (rawNotes.isBlank()) {
            return FormattedReleaseNotes(cleanText = "", links = emptyList())
        }

        val normalizedInput = rawNotes.replace("\r\n", "\n").replace('\r', '\n')
        val outputLines = mutableListOf<String>()
        val collectedLinks = LinkedHashMap<String, FormattedReleaseLink>()

        for (rawLine in normalizedInput.split('\n')) {
            val trimmedLine = rawLine.trim()
            if (trimmedLine.isEmpty()) {
                if (outputLines.isNotEmpty() && outputLines.last().isNotEmpty()) {
                    outputLines.add("")
                }
                continue
            }

            // Skip horizontal rules like --- or ***
            if (trimmedLine == "---" || trimmedLine == "***" || trimmedLine == "___") {
                continue
            }

            // Handle GitHub auto-generated "**Full Changelog**: https://.../compare/v1.0.9...v1.0.10"
            val changelogMatch = fullChangelogLineRegex.matchEntire(trimmedLine)
            if (changelogMatch != null) {
                val url = changelogMatch.groupValues[1].trim().replace(trailingPunctuationRegex, "")
                val compareLabel = buildCompareBadgeLabel(url)
                collectedLinks.putIfAbsent(
                    url,
                    FormattedReleaseLink(
                        label = compareLabel,
                        url = url,
                        isFullChangelog = true
                    )
                )
                continue
            }

            var line = trimmedLine
            line = headingPrefixRegex.replace(line, "")
            line = bulletPrefixRegex.replace(line, "• ")

            // Extract Markdown links [title](https://...)
            line = markdownLinkRegex.replace(line) { match ->
                val linkText = match.groupValues[1].trim()
                val linkUrl = match.groupValues[2].trim().replace(trailingPunctuationRegex, "")
                val isCompare = linkUrl.contains("/compare/", ignoreCase = true)
                collectedLinks.putIfAbsent(
                    linkUrl,
                    FormattedReleaseLink(
                        label = if (isCompare) buildCompareBadgeLabel(linkUrl) else linkText,
                        url = linkUrl,
                        isFullChangelog = isCompare
                    )
                )
                linkText
            }

            // Extract bare URLs so ugly long https:// strings don't clutter release notes
            line = rawUrlRegex.replace(line) { match ->
                val linkUrl = match.value.trim().replace(trailingPunctuationRegex, "")
                val isCompare = linkUrl.contains("/compare/", ignoreCase = true)
                collectedLinks.putIfAbsent(
                    linkUrl,
                    FormattedReleaseLink(
                        label = if (isCompare) buildCompareBadgeLabel(linkUrl) else buildShortUrlLabel(linkUrl),
                        url = linkUrl,
                        isFullChangelog = isCompare
                    )
                )
                ""
            }

            // Strip Markdown formatting markers after URLs are safely extracted
            line = boldDoubleAsteriskRegex.replace(line, "$1")
            line = boldDoubleUnderscoreRegex.replace(line, "$1")
            line = inlineCodeRegex.replace(line, "$1")
            line = line.replace("**", "").replace("__", "").replace("`", "")
            line = line.replace(Regex("""\s{2,}"""), " ").trim()

            // Remove dangling prefixes like "Full Changelog:" left after URL stripping
            if (line.equals("Full Changelog:", ignoreCase = true) ||
                line.equals("Full Changelog", ignoreCase = true)
            ) {
                continue
            }

            if (line.isNotEmpty() && line != "•") {
                outputLines.add(line)
            }
        }

        while (outputLines.isNotEmpty() && outputLines.last().isEmpty()) {
            outputLines.removeAt(outputLines.lastIndex)
        }

        return FormattedReleaseNotes(
            cleanText = outputLines.joinToString("\n"),
            links = collectedLinks.values.toList()
        )
    }

    private fun buildCompareBadgeLabel(url: String): String {
        val compareRange = url.substringAfter("/compare/", "")
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (compareRange.contains("...")) {
            val parts = compareRange.split("...", limit = 2)
            val from = parts.getOrNull(0).orEmpty().trim()
            val to = parts.getOrNull(1).orEmpty().trim()
            if (from.isNotBlank() && to.isNotBlank() && from.length <= 20 && to.length <= 20) {
                return "$from → $to"
            }
        }
        return ""
    }

    private fun buildShortUrlLabel(url: String): String {
        val withoutScheme = url.removePrefix("https://").removePrefix("http://")
        val host = withoutScheme.substringBefore('/').removePrefix("www.")
        val lastSegment = withoutScheme.substringAfterLast('/', "").substringBefore('?').substringBefore('#')
        return if (lastSegment.isNotBlank() && lastSegment.length <= 24) {
            "$host/$lastSegment"
        } else {
            host.ifBlank { url }
        }
    }
}
