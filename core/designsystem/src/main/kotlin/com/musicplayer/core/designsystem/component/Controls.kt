package com.musicplayer.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.musicplayer.core.designsystem.theme.TouchTarget

/**
 * Botão principal (play/pause): circular, destacado e maior que os demais controles.
 * [contentDescription] deve vir de recurso de string.
 */
@Composable
fun PrimaryPlayButton(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier.size(TouchTarget.primaryControl).semantics { role = Role.Button },
    ) {
        Icon(painter = icon, contentDescription = contentDescription, modifier = Modifier.size(TouchTarget.primaryControl / 2))
    }
}

/** Controle secundário (anterior, próxima, shuffle, repeat). [active] indica estado ligado. */
@Composable
fun ControlIconButton(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier.size(TouchTarget.control),
    ) {
        Icon(painter = icon, contentDescription = contentDescription)
    }
}
