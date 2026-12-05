package com.realworldmagic.artoolbox.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.ui.graphics.vector.ImageVector
import com.realworldmagic.artoolbox.R

/** Every tool on the home grid. Order here is the order on screen. */
enum class Tool(
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
    val needsCamera: Boolean = true,
) {
    MEASURE(R.string.tool_measure, R.string.tool_measure_desc, Icons.Filled.Straighten),
    COLOR(R.string.tool_color, R.string.tool_color_desc, Icons.Filled.Palette),
    SHAPES(R.string.tool_shapes, R.string.tool_shapes_desc, Icons.Filled.Category),
    FACE(R.string.tool_face, R.string.tool_face_desc, Icons.Filled.Face),
    LEVEL(R.string.tool_level, R.string.tool_level_desc, Icons.Filled.CenterFocusStrong),
    HISTORY(R.string.tool_history, R.string.tool_history_desc, Icons.Filled.History, needsCamera = false),
}
