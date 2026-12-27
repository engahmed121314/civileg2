// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/**
 * Every type that implements [UtilizationBearing] states its own [UtilizationBearing.utilizationMarkerCheck].
 *
 * The interface used to default that field to null, so a result type could mark its ratio as a placeholder and name
 * no check, and every surface printed an anonymous n/a. The default is gone; this test keeps it gone and fails on the
 * first type whose hierarchy leaves the field to an interface default instead of stating it.
 *
 * It names no engine. It asks the classpath which types implement the interface, so an engine added tomorrow is
 * covered the day it appears, without anyone remembering to add a line here.
 */
class UtilizationBearingContractTest {

    @Test
    fun everyImplementorStatesItsOwnMarkerCheck() {
        val implementors = implementors()
        assertTrue(
            "the scan found no implementor of UtilizationBearing, so it proved nothing. Roots read: ${scanRoots()}",
            implementors.isNotEmpty()
        )
        val inherited = implementors.filter { (_, statesOwn) -> !statesOwn }.keys.sorted()
        assertTrue(
            "these types implement UtilizationBearing without stating utilizationMarkerCheck in a class of their " +
                "own, so a marked ratio can reach a surface with no check named: $inherited",
            inherited.isEmpty()
        )
    }

    /** Type name to whether a class in its hierarchy declares the getter, rather than an interface supplying it. */
    private fun implementors(): Map<String, Boolean> {
        val out = sortedMapOf<String, Boolean>()
        for (name in classNames()) {
            val type = try {
                Class.forName(name, false, javaClass.classLoader)
            } catch (_: Throwable) {
                // Not loadable off the device (Compose, Android framework types). No result type lives there.
                continue
            }
            if (!UtilizationBearing::class.java.isAssignableFrom(type)) continue
            if (type.isInterface || java.lang.reflect.Modifier.isAbstract(type.modifiers)) continue
            out[type.name] = statesOwnGetter(type)
        }
        return out
    }

    private fun statesOwnGetter(type: Class<*>): Boolean {
        var current: Class<*>? = type
        while (current != null) {
            if (current.declaredMethods.any { it.name == GETTER && it.parameterCount == 0 }) return true
            current = current.superclass
        }
        // Nothing in the class chain declares it, so whatever resolves the call is an interface default: forbidden.
        return false
    }

    private fun classNames(): List<String> {
        val out = LinkedHashSet<String>()
        for (root in scanRoots()) {
            val file = File(root)
            when {
                file.isDirectory -> file.walkTopDown()
                    .filter { it.isFile && it.name.endsWith(".class") }
                    .forEach { classFile ->
                        val relative = classFile.relativeTo(file).path.replace(File.separatorChar, '/')
                        if (relative.startsWith(PREFIX)) {
                            out += relative.removeSuffix(".class").replace('/', '.')
                        }
                    }
                file.isFile && file.name.endsWith(".jar") -> ZipFile(file).use { zip ->
                    for (entry in zip.entries()) {
                        if (entry.name.startsWith(PREFIX) && entry.name.endsWith(".class")) {
                            out += entry.name.removeSuffix(".class").replace('/', '.')
                        }
                    }
                }
            }
        }
        return out.toList()
    }

    /**
     * The test classpath, plus the roots this module's and the calculations module's classes load from, so the scan
     * still sees both when a test worker keeps them off java.class.path.
     */
    private fun scanRoots(): List<String> {
        val fromClasspath = System.getProperty("java.class.path").orEmpty().split(File.pathSeparatorChar)
        val fromModules = listOf(UtilizationBearing::class.java, UtilizationDisplay::class.java).mapNotNull { type ->
            type.protectionDomain?.codeSource?.location?.toURI()?.let { File(it).path }
        }
        return (fromClasspath + fromModules).filter { it.isNotBlank() }.distinct()
    }

    private companion object {
        const val GETTER = "getUtilizationMarkerCheck"
        const val PREFIX = "com/civileg/app/"
    }
}
