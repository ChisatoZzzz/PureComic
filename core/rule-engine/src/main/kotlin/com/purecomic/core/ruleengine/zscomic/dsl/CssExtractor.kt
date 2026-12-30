package com.purecomic.core.ruleengine.zscomic.dsl

import org.jsoup.nodes.Element

object CssExtractor {

    fun selectElements(root: Element, rawSelector: String): List<Element> {
        val selector = rawSelector.trim()
        if (selector.isEmpty()) return listOf(root)
        return runCatching { root.select(selector).toList() }.getOrDefault(emptyList())
    }

    /**
     * Evaluates `<selector>@<attr>` against [root].
     * When `<selector>` is blank (e.g. `@href` or `@text`), reads directly from [root] itself.
     */
    fun extractValue(root: Element, expression: String): String {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return ""

        val atIndex = trimmed.lastIndexOf('@')
        val selector: String
        val attr: String
        if (atIndex >= 0) {
            selector = trimmed.substring(0, atIndex).trim()
            attr = trimmed.substring(atIndex + 1).trim().ifEmpty { "text" }
        } else {
            val lower = trimmed.lowercase()
            if (lower in BARE_ATTRIBUTES || (lower.startsWith("data-") && BARE_ATTR_TOKEN_REGEX.matches(trimmed))) {
                return readAttribute(root, trimmed).trim()
            }
            if (lower == "title" || lower == "style") {
                val attrVal = root.attr(trimmed).trim()
                return if (attrVal.isNotEmpty()) {
                    attrVal
                } else {
                    runCatching { root.selectFirst(trimmed)?.text()?.trim().orEmpty() }.getOrDefault("")
                }
            }
            selector = trimmed
            attr = "text"
        }

        val target = if (selector.isEmpty()) {
            root
        } else {
            runCatching { root.selectFirst(selector) }.getOrNull() ?: return ""
        }

        return readAttribute(target, attr).trim()
    }

    private fun readAttribute(element: Element, attr: String): String = when (attr.lowercase()) {
        "text" -> element.text()
        "owntext" -> element.ownText()
        "html", "innerhtml" -> element.html()
        "outerhtml" -> element.outerHtml()
        else -> element.attr(attr)
    }

    private val BARE_ATTRIBUTES = setOf(
        "href",
        "src",
        "data-src",
        "data-original",
        "data-url",
        "data-echo",
        "data-lazy-src",
        "alt",
        "text",
        "owntext",
        "html",
        "innerhtml",
        "outerhtml",
        "value",
        "class",
        "id",
        "list",
    )
    private val BARE_ATTR_TOKEN_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_-]*$")
}
