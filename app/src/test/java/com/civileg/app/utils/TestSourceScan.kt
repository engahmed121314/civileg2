// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import java.io.File

/**
 * Shared reading for the guards that scan the test sources - the retired-coefficient guard and the
 * formula-compared-to-itself guard. Two things they both need: which files are test sources, and what a
 * file says in code rather than in prose.
 */
internal object TestSourceScan {

    /** Every .kt file in a src/test or src/androidTest source set, in the app module and in every core module. */
    fun testFiles(excludeNames: Set<String>): List<File> =
        repositoryRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in excludeNames }
            .filter {
                val p = it.invariantSeparatorsPath
                (p.contains("/src/test/") || p.contains("/src/androidTest/")) && !p.contains("/build/")
            }
            .sortedBy { it.path }
            .toList()

    /** The repository root: the nearest directory above the runner's working directory with settings.gradle.kts. */
    fun repositoryRoot(): File {
        System.getProperty("civileg.scan.root")?.let { return File(it) }
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        throw AssertionError("repository root not found above " + File(".").absolutePath)
    }

    /** Path from the repository root, so a record says the same thing on any machine. */
    fun pathOf(file: File): String = file.relativeTo(repositoryRoot()).invariantSeparatorsPath

    /**
     * The file's lines with comments removed, numbered from 1.
     *
     * [blankStrings] clears the contents of string literals as well, which is what a scan for expressions
     * wants (a sentence is not an expression). With it false the literal is kept, which is what a scan for a
     * number wants: a retired constant inside an expected string is still a live occurrence.
     */
    fun codeLines(file: File, blankStrings: Boolean = false): List<Pair<Int, String>> =
        codeLines(file.readText(), blankStrings)

    fun codeLines(text: String, blankStrings: Boolean = false): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        val line = StringBuilder()
        var number = 1
        var i = 0
        var inBlockComment = false
        var inString = false
        var inRawString = false
        fun put(c: Char) { if (!blankStrings) line.append(c) }
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\n' -> {
                    out += number to line.toString()
                    line.setLength(0)
                    number++
                    i++
                }
                inBlockComment -> {
                    if (c == '*' && i + 1 < text.length && text[i + 1] == '/') {
                        inBlockComment = false
                        i += 2
                    } else i++
                }
                inRawString -> {
                    if (c == '"' && text.startsWith("\"\"\"", i)) {
                        inRawString = false
                        i += 3
                    } else {
                        put(c)
                        i++
                    }
                }
                inString -> {
                    put(c)
                    if (c == '\\' && i + 1 < text.length) {
                        put(text[i + 1])
                        i += 2
                    } else {
                        if (c == '"') inString = false
                        i++
                    }
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    inBlockComment = true
                    i += 2
                }
                c == '"' && text.startsWith("\"\"\"", i) -> {
                    inRawString = true
                    i += 3
                }
                c == '"' -> {
                    inString = true
                    put(c)
                    i++
                }
                else -> {
                    line.append(c)
                    i++
                }
            }
        }
        out += number to line.toString()
        return out
    }

    /**
     * The arguments of the call whose opening parenthesis is at [openParen], split at the top-level commas.
     * Returns an empty list when the call is not closed.
     */
    fun arguments(code: String, openParen: Int): List<String> {
        val args = ArrayList<String>()
        val current = StringBuilder()
        var depth = 0
        var i = openParen
        while (i < code.length) {
            val c = code[i]
            when {
                c == '(' || c == '[' || c == '{' -> {
                    depth++
                    if (depth > 1) current.append(c)
                }
                c == ')' || c == ']' || c == '}' -> {
                    depth--
                    if (depth == 0) {
                        args += current.toString()
                        return args
                    }
                    current.append(c)
                }
                c == ',' && depth == 1 -> {
                    args += current.toString()
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        return emptyList()
    }
}
