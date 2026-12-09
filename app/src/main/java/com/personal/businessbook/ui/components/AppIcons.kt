package com.personal.businessbook.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Two Material icons drawn locally so we don't need the large extended-icons library. */
object AppIcons {
    val Download: ImageVector by lazy { icon("Download", "M5,20h14v-2H5V20z M19,9h-4V3H9v6H5l7,7L19,9z") }
    val Payments: ImageVector by lazy {
        icon(
            "Payments",
            "M19,14V6c0,-1.1 -0.9,-2 -2,-2H3c-1.1,0 -2,0.9 -2,2v8c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2z" +
                "M10,13c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3z" +
                "M23,7v11c0,1.1 -0.9,2 -2,2H4v-2h17V7h2z",
        )
    }

    private fun icon(name: String, path: String) = ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black)).build()
}
