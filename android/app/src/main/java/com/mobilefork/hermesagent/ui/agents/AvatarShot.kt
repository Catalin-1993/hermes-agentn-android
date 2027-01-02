package com.mobilefork.hermesagent.ui.agents

import com.mobilefork.hermesagent.data.AvatarBody

/** What of a character a picture shows: how many pixels one unit of its body takes, and how far down the picture its floor is. */
internal data class AvatarShot(val unit: Float, val floor: Float) {
    fun toward(o: AvatarShot, part: Float) = AvatarShot(unit + (o.unit - unit) * part, floor + (o.floor - floor) * part)

    /** Sets the camera of [frame] for a picture [width] by [height]. */
    fun onto(frame: AvatarFrame, width: Float, height: Float) {
        frame.tall = height / unit
        frame.level = (floor - height / 2f) / unit
        frame.aspect = width / height
    }
}

/** From [top] down to [low], and [wide] to each side, in the measure the bodies are built in; the floor is at 0. */
private class Cut(val top: Float, val low: Float, val wide: Float)

private fun cuts(body: AvatarBody): List<Cut> = when (body) {
    // Head and shoulders; down to the belly with room for its hands; all of it, with room to raise its arms and leap.
    AvatarBody.Puf, AvatarBody.Kit, AvatarBody.Sage, AvatarBody.Bo, AvatarBody.Miri, AvatarBody.Pico, AvatarBody.Tex, AvatarBody.Fulg, AvatarBody.Luno -> listOf(Cut(2.38f, 0.80f, 0.84f), Cut(2.34f, 0.36f, 1.06f), Cut(2.46f, -0.16f, 1.22f))
    AvatarBody.Volt -> listOf(Cut(2.30f, 0.92f, 0.80f), Cut(2.56f, 0.40f, 1.10f), Cut(2.70f, -0.12f, 1.30f))
}

/** Head and shoulders in a picture this large. */
internal fun headShot(body: AvatarBody, width: Float, height: Float): AvatarShot = shotOf(body, width, height, 0f, 0f, 0f)

/**
 * The camera: it goes from one cut to the next as the stage opens, 0 to 2. [headroom] and [footroom] are what is
 * written over the picture at its top and bottom.
 */
internal fun shotOf(body: AvatarBody, width: Float, height: Float, open: Float, headroom: Float, footroom: Float): AvatarShot {
    val cuts = cuts(body)
    fun of(index: Int): AvatarShot {
        val cut = cuts[index]
        val top = if (index == 0) 0f else headroom
        val room = (height - top - (if (index == 2) footroom else 0f)).coerceAtLeast(1f)
        val unit = minOf(room / (cut.top - cut.low), width / (2f * cut.wide))
        // Standing on the lower edge of its room, or cut by it; in the middle of what is left over on a tall screen.
        val spare = room - unit * (cut.top - cut.low)
        return AvatarShot(unit, top + spare * (if (index == 2) 0.55f else if (index == 1) 1f else 0.5f) + cut.top * unit)
    }
    val from = open.toInt().coerceIn(0, 1)
    return of(from).toward(of(from + 1), (open - from).coerceIn(0f, 1f))
}
