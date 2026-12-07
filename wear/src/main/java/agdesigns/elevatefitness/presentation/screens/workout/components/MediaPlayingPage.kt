package agdesigns.elevatefitness.presentation.screens.workout.components

import agdesigns.elevatefitness.presentation.screens.common.oneHandedAction
import agdesigns.elevatefitness.presentation.screens.common.rememberOneHandedAction
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.screens.common.MediaPlayingState
import agdesigns.elevatefitness.presentation.screens.common.TextHeaderWithMarquee
import agdesigns.elevatefitness.presentation.screens.common.VignetteImage
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import agdesigns.elevatefitness.presentation.screens.common.ControlButtonRow
import agdesigns.elevatefitness.presentation.screens.common.ControlIconButton
import agdesigns.elevatefitness.presentation.screens.common.isLargeScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.ui.platform.LocalConfiguration
import agdesigns.elevatefitness.presentation.screens.common.PlayerLayout

@Composable
fun MediaPlayingPage(
    mediaState: MediaPlayingState,
    ambientMode: AmbientMode,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    raiseVolume: () -> Unit,
    lowerVolume: () -> Unit
) {
    val playPauseAction = rememberOneHandedAction()
    PlayerLayout(
        mediaDisplay = {
            if (mediaState.title == null) {
                TextHeaderWithMarquee(
                    title = stringResource(R.string.no_media_playing),
                    subtitle = stringResource(R.string.no_media_playing_desc),
                    ambientMode = ambientMode
                )
            } else {
                TextHeaderWithMarquee(
                    title = mediaState.title,
                    subtitle = mediaState.artist ?: stringResource(R.string.no_artist),
                    ambientMode = ambientMode
                )
            }
        },
        controlButtons = {
            ControlButtonRow(
                leftButton = {
                    ControlIconButton(
                        onClick = onPrevious,
                        icon = Icons.Default.SkipPrevious,
                        contentDescription = stringResource(R.string.media_previous),
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                middleButton = {
                    ControlIconButton(
                        onClick = onPlayPause,
                        icon = if (mediaState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(
                            if (mediaState.isPlaying) R.string.media_pause else R.string.media_play
                        ),
                        modifier = Modifier.fillMaxSize(),
                        iconSize = if (LocalConfiguration.current.isLargeScreen) 38.dp else 32.dp,
                        gestureAction = playPauseAction,
                    )
                },
                rightButton = {
                    ControlIconButton(
                        onClick = onNext,
                        icon = Icons.Default.SkipNext,
                        contentDescription = stringResource(R.string.media_next),
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        },
        buttons = {
            Row {
                IconButton(
                    colors = IconButtonDefaults.outlinedIconButtonColors(),
                    border = if (ambientMode is AmbientMode.Interactive)
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    else null,
                    shapes = IconButtonDefaults.shapes(MaterialTheme.shapes.medium),
                    onClick = lowerVolume
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeDown,
                        stringResource(R.string.lower_audio_volume)
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    colors = IconButtonDefaults.outlinedIconButtonColors(),
                    border = if (ambientMode is AmbientMode.Interactive)
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    else null,
                    shapes = IconButtonDefaults.animatedShapes (
                        shape = MaterialTheme.shapes.extraLarge,
                        pressedShape = MaterialTheme.shapes.medium
                    ),
                    onClick = raiseVolume
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp,
                        stringResource(R.string.raise_audio_volume)
                    )
                }
            }
        },
        background = {
            if (mediaState.artwork != null && ambientMode is AmbientMode.Interactive) {
                VignetteImage(
                    mediaState.artwork.asImageBitmap(),
                    alpha = 0f
                )
            }
        }
    )
}