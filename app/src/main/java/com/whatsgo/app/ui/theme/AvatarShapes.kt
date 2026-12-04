package com.whatsgo.app.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** The chosen photo outline, for the chat lists. */
val LocalAvatarStyle = compositionLocalOf { AvatarStyle.CIRCLE }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvatarStyle.shape(): Shape = when (this) {
    AvatarStyle.CIRCLE -> CircleShape
    AvatarStyle.SQUIRCLE -> RoundedCornerShape(18.dp)
    AvatarStyle.COOKIE -> MaterialShapes.Cookie9Sided.toShape()
    AvatarStyle.CLOVER -> MaterialShapes.Clover4Leaf.toShape()
}
