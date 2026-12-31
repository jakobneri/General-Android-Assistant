package com.n3ri.assistant.tools

/**
 * Finds what a spoken name means: first the same name, then a name with the same word, then a part of a name.
 * An empty list means that nothing matches, more than one entry means that the owner must choose.
 */
fun <T> match(all: List<T>, wanted: String, name: (T) -> String): List<T> {
    val text = wanted.trim().lowercase()
    val tests = listOf<(String) -> Boolean>(
        { it == text },
        { text in it.split(' ', '-', ',') },
        { it.startsWith(text) },
        { text in it },
    )
    return tests.firstNotNullOfOrNull { test -> all.filter { test(name(it).trim().lowercase()) }.ifEmpty { null } }.orEmpty()
}

/** More would let an AI client read a private list letter by letter. */
private const val MAX_SECRET = 5

/** One result of [match], or a reason. If nothing matches, it names all choices, except for [secret] ones: of those it names only a few that match. */
fun <T> matchOne(all: List<T>, wanted: String, kind: String, secret: Boolean = false, name: (T) -> String): T {
    val found = match(all, wanted, name)
    if (found.size == 1) return found.single()
    if (secret && found.size > MAX_SECRET) throw ToolProblem("„$wanted“ passt zu ${found.size} Einträgen. Frag nach dem vollen Namen.")
    val choices = found.ifEmpty { all }.map(name).distinct().sorted()
    throw ToolProblem(
        when {
            found.isNotEmpty() -> "„$wanted“ passt zu mehreren: ${choices.joinToString()}. Frag, was gemeint ist."
            secret || choices.isEmpty() -> "$kind „$wanted“ gibt es nicht."
            else -> "$kind „$wanted“ gibt es nicht. Vorhanden: ${choices.take(40).joinToString()}."
        },
    )
}
