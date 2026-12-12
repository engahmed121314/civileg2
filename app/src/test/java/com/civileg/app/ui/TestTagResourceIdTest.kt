package com.civileg.app.ui

import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A test tag has to reach the accessibility tree, not only the semantics tree.
 *
 * An on-device walk (uiautomator) reads resource ids off the accessibility nodes. Compose publishes a
 * test tag there only when the root node carries testTagsAsResourceId, which is what
 * [publishTestTagsAsResourceIds] adds. Without it the dump has no resource-id for any Compose node and a
 * walk falls back to matching visible labels - English literals on a device that may be running in
 * Arabic - which misses whatever the page does.
 *
 * The second test is the control: the same tagged node, without the root modifier, publishes nothing.
 * It is what makes the first test mean something.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TestTagResourceIdTest {

    @get:Rule
    val rule = createComposeRule()

    private val probeTag = "field_probe"

    /** Every resource id the accessibility tree below [host] publishes, the root node included. */
    private fun publishedResourceIds(host: View): Set<String> {
        val provider: AccessibilityNodeProvider = checkNotNull(host.accessibilityNodeProvider) {
            "the compose view publishes no accessibility node provider"
        }
        val found = LinkedHashSet<String>()
        val pending = ArrayDeque<Int>()
        val visited = HashSet<Int>()
        pending.add(AccessibilityNodeProvider.HOST_VIEW_ID)
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            val info: AccessibilityNodeInfo = provider.createAccessibilityNodeInfo(id) ?: continue
            info.viewIdResourceName?.let { found.add(it) }
            for (index in 0 until info.childCount) pending.add(info.getChildId(index))
        }
        return found
    }

    @Test
    fun aTaggedNodeSurfacesItsTagAsAResourceId() {
        var host: View? = null
        rule.setContent {
            host = LocalView.current
            Box(modifier = Modifier.publishTestTagsAsResourceIds()) {
                Text(
                    text = "a label the walk must not need to read",
                    modifier = Modifier.testTag(probeTag)
                )
            }
        }
        rule.waitForIdle()

        val rootConfig = rule.onRoot().fetchSemanticsNode().config
        assertTrue(
            "the composition root does not carry testTagsAsResourceId",
            rootConfig.getOrNull(SemanticsProperties.TestTagsAsResourceId) == true
        )
        val ids = publishedResourceIds(checkNotNull(host) { "the composition published no host view" })
        assertTrue(
            "the test tag is not published as a resource id; ids published: $ids",
            ids.contains(probeTag)
        )
    }

    @Test
    fun withoutTheRootModifierTheTagIsNotPublished() {
        var host: View? = null
        rule.setContent {
            host = LocalView.current
            Box {
                Text(
                    text = "a label the walk must not need to read",
                    modifier = Modifier.testTag(probeTag)
                )
            }
        }
        rule.waitForIdle()

        val ids = publishedResourceIds(checkNotNull(host) { "the composition published no host view" })
        assertFalse(
            "a tag reached the accessibility tree with no root modifier, so the test proves nothing; ids published: $ids",
            ids.contains(probeTag)
        )
    }
}
