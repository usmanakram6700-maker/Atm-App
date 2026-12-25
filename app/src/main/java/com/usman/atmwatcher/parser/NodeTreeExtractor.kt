package com.usman.atmwatcher.parser

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.usman.atmwatcher.model.ExtractedNode
import com.usman.atmwatcher.model.NodeBounds

/**
 * Traverses an [AccessibilityNodeInfo] tree and produces a flat list of [ExtractedNode]s.
 *
 * Security / Privacy guarantee:
 * - Never reads or stores text from password fields (`node.isPassword == true`).
 * - Only records the boolean `isPassword = true` flag so the parser can detect a login screen.
 */
object NodeTreeExtractor {

    private const val MAX_DEPTH = 40
    private const val MAX_NODES = 1500

    fun extract(root: AccessibilityNodeInfo?): List<ExtractedNode> {
        if (root == null) return emptyList()
        val results = mutableListOf<ExtractedNode>()
        traverse(root, depth = 0, results = results)
        return results
    }

    private fun traverse(
        node: AccessibilityNodeInfo,
        depth: Int,
        results: MutableList<ExtractedNode>
    ) {
        if (depth > MAX_DEPTH || results.size >= MAX_NODES) return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val bounds = NodeBounds(rect.left, rect.top, rect.right, rect.bottom)

        val isPassword = node.isPassword
        // NEVER extract user-entered text from password fields; hintText is only the field placeholder
        val safeText = if (isPassword) "" else node.text?.toString()?.trim().orEmpty()
        val safeDesc = if (isPassword) null else node.contentDescription?.toString()?.trim()
        val safeHint = node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        if (isPassword || safeText.isNotEmpty() || !safeDesc.isNullOrEmpty() || safeHint != null) {
            results.add(
                ExtractedNode(
                    text = safeText,
                    contentDescription = safeDesc,
                    hintText = safeHint,
                    viewId = node.viewIdResourceName,
                    className = node.className?.toString(),
                    isPassword = isPassword,
                    bounds = bounds
                )
            )
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            try {
                traverse(child, depth + 1, results)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }
}
