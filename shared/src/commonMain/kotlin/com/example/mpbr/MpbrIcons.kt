package com.example.mpbr

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The three Material "Filled" icons the UI uses (Save, FolderOpen, Edit), as local
 * vectors with the standard 24×24 Material path data. Replaces the
 * material-icons-extended dependency, which Compose Multiplatform no longer ships.
 */
object MpbrIcons {
    private fun icon(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(pathData), fill = SolidColor(Color.Black))
            .build()

    val Save: ImageVector by lazy {
        icon("Filled.Save",
            "M17,3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V7l-4,-4z" +
            "M12,19c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3z" +
            "M15,9H5V5h10v4z")
    }

    val FolderOpen: ImageVector by lazy {
        icon("Filled.FolderOpen",
            "M20,6h-8l-2,-2H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8" +
            "c0,-1.1 -0.9,-2 -2,-2zM20,18H4V8h16v10z")
    }

    val Edit: ImageVector by lazy {
        icon("Filled.Edit",
            "M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25z" +
            "M20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0" +
            "l-1.83,1.83 3.75,3.75 1.83,-1.83z")
    }
}
