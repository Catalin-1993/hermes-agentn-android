package com.mobilefork.hermesagent.ui.agents

import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mobilefork.hermesagent.data.AvatarChoice
import com.mobilefork.hermesagent.data.avatarChoiceOf
import com.mobilefork.hermesagent.data.avatarInitials
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.data.AgentProfile
import com.mobilefork.hermesagent.ui.theme.hermesAvatarPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue

/** The agent's picture at rest, in a circle: its character, an uploaded photo, or its initials. */
@Composable
fun AgentAvatar(
    agent: AgentProfile,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val choice = remember(agent.avatarPath) { avatarChoiceOf(agent.avatarPath) }
    var picture by remember(agent.avatarPath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(agent.avatarPath) {
        val photo = choice as? AvatarChoice.Photo ?: return@LaunchedEffect
        picture = withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(photo.path)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(modifier = modifier.size(size).clip(CircleShape)) {
        val current = picture
        when {
            current != null -> Image(
                bitmap = current,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            choice is AvatarChoice.Initials -> AgentInitials(name = agent.name, size = size)
            // Never blank: a photo that is still loading, or gone, shows the automatic character.
            else -> (livingLookOf(agent) ?: automaticLook(agent)).let { StillCharacter(it) }
        }
    }
}

/** One or two letters on the agent's own colour, the same colour its automatic face uses. */
@Composable
private fun AgentInitials(name: String, size: Dp) {
    val seed = remember(name) { name.trim().lowercase().hashCode().absoluteValue }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(hermesAvatarPalette[seed % hermesAvatarPalette.size]),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = avatarInitials(name),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * 0.38f).sp,
            maxLines = 1,
        )
    }
}

/** A group's picture, or its first members' avatars overlapping inside the same size. */
@Composable
fun GroupAvatar(
    members: List<AgentProfile>,
    avatarPath: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    if (avatarPath.isNotBlank()) {
        AgentAvatar(
            agent = AgentProfile(id = "group", name = "group", avatarPath = avatarPath),
            size = size,
            modifier = modifier,
        )
        return
    }
    val shown = members.take(2)
    Box(modifier = modifier.size(size)) {
        val small = size * 0.66f
        when (shown.size) {
            0 -> Unit
            1 -> AgentAvatar(agent = shown[0], size = size)
            else -> {
                AgentAvatar(agent = shown[0], size = small, modifier = Modifier.align(Alignment.TopStart))
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(small)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                ) {
                    AgentAvatar(agent = shown[1], size = small)
                }
            }
        }
    }
}
