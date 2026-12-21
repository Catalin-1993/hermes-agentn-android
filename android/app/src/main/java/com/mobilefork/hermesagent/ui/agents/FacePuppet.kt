package com.mobilefork.hermesagent.ui.agents

import com.mobilefork.hermesagent.voice.MouthShape
import com.mobilefork.hermesagent.voice.VoiceMood
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Everything a character's drawing needs to know about its face at one moment. Angles are in radians. */
class FacePose {
    /** Turned to its left or right, down (+) or up, and tipped to a side. */
    var yaw = 0f
    var pitch = 0f
    var roll = 0f

    /** Up and down with its breath, in head radii, and how much it is squashed (+) or stretched. */
    var lift = 0f
    var squash = 0f

    /** 1 open, 0 shut, a little over 1 wide with interest. */
    var eyeLeft = 1f
    var eyeRight = 1f

    /** Where the eyes look inside the face, -1..1 each way. */
    var gazeX = 0f
    var gazeY = 0f

    /** Brows: raised (+) or pulled down, and their inner ends up with worry (+) or down with focus. */
    var brow = 0f
    var browTilt = 0f

    /** The lower lids pushed up by a real smile. */
    var joy = 0f

    /** Corners of the mouth up (+) or down, and one of them a little higher than the other. */
    var smile = 0.5f
    var skew = 0f

    /** Leaning towards the person (+) or back. */
    var lean = 0f
    var mouth = MouthShape.Closed

    /** How strongly its light shines, with the voice. */
    var glow = 0f

    /** How busy it is: the sparks that circle it while it works something out. */
    var busy = 0f

    /** Its arms, where it has them: degrees away from hanging, out to the side (+) or in across the body. */
    var armLeft = 14f
    var armRight = 14f

    /** Seconds of its life, for whatever sways by itself. */
    var time = 0f
}

/** What the agent has in hand, as far as a face can show it. */
enum class AgentTask {
    /** Nothing in particular. */
    General,

    /** Looking for something out there: the web, a page. */
    Searching,

    /** Going through a text line by line. */
    Reading,

    /** Writing: a file, a command. */
    Typing,

    /** Using the phone. */
    Phone,

    /** Trying to remember. */
    Recalling,

    /** Setting out steps. */
    Planning,
}

/**
 * Moves a face the way a person moves one. The eyes jump from point to point and rest there, and the head
 * comes after them; the lids follow the eyes; it blinks when it looks elsewhere and between its phrases.
 * Speaking, it takes a new posture with each phrase and marks the strong syllables with its head and brows.
 * Working, its eyes do what the work needs. It nods when a task is handed to it and when one is done, and
 * shakes its head when a step fails. Plain arithmetic with no drawing in it; [seed] keeps two faces from
 * moving as one.
 */
class FacePuppet(seed: Int = 1) {
    val pose = FacePose()
    private val random = Random(seed)
    private val phase = (seed and 0xFF) * 0.37f

    private val yaw = Spring(46f)
    private val pitch = Spring(70f)
    private val roll = Spring(24f)
    private val squash = Spring(150f, damping = 0.6f)
    private val lean = Spring(16f)
    private val eyeX = Spring(1_900f)
    private val eyeY = Spring(1_900f)
    private val lidAim = Spring(260f, start = 1f)
    private val brow = Spring(130f)
    private val browTilt = Spring(70f)
    private val joy = Spring(60f)
    private val smile = Spring(55f, start = 0.5f)
    private val skew = Spring(30f)
    private val glow = Spring(120f)
    private val busy = Spring(22f)
    private val armLeft = Spring(70f, damping = 0.72f, start = 14f)
    private val armRight = Spring(70f, damping = 0.72f, start = 14f)
    private var beat = 0

    // Where the eyes rest, and for how long still.
    private var lookX = 0f
    private var lookY = 0f
    private var restIn = 0.6f + random.nextFloat()
    private var readAt = 0
    private var readLine = 0

    private var blinkIn = 0.8f + random.nextFloat() * 2.6f
    private var blinkAt = -1f
    private var blinkLength = 1f
    private var sideIn = 2f + random.nextFloat() * 2f
    private var side = if (random.nextBoolean()) 1f else -1f

    // The phrase being said: its posture, and how long the mouth has been shut.
    private var phraseYaw = 0f
    private var phrasePitch = 0f
    private var phraseRoll = 0f
    private var quiet = 1f
    private var level = 0f
    private var accent = 0f
    private var browAccent = 0f
    private var sinceAccent = 1f

    private var nod = 0f
    private var nodClock = 0f
    private var shake = 0f
    private var heard = 0f
    private var listenIn = 3f
    private var glad = 0f
    private var sorry = 0f

    private var lastAct = AgentPresence.Idle
    private var lastSetbacks = 0

    /**
     * Moves on by [dt] seconds. [mouth] is the voice's mouth, null in silence; [listening] is how loud the
     * person is; [setbacks] counts the steps of this turn that failed. With [still] (animations turned off
     * in Android) only the mouth, the blink and the expression change.
     */
    fun step(
        dt: Float,
        presence: AgentPresence,
        mouth: MouthShape?,
        mood: VoiceMood,
        listening: Float = 0f,
        still: Boolean = false,
        task: AgentTask = AgentTask.General,
        setbacks: Int = 0,
    ) {
        val step = dt.coerceIn(0f, 0.1f)
        pose.time += step
        val t = pose.time + phase
        val speaking = mouth != null
        val act = if (speaking) AgentPresence.Speaking else presence
        react(act, setbacks)

        val open = mouth?.open ?: 0f
        if (speaking) speech(open, step) else quiet = 1f
        if (act == AgentPresence.Listening) attention(listening, step) else heard = 0f
        sideIn -= step
        if (sideIn <= 0f) {
            side = -side
            sideIn = 2.6f + random.nextFloat() * 2.8f
        }
        restIn -= step
        if (restIn <= 0f) lookElsewhere(act, task)

        nodClock += step
        nod *= 1f - ease(2.6f, step)
        accent *= 1f - ease(6.5f, step)
        browAccent *= 1f - ease(3.2f, step)
        shake *= 1f - ease(2.0f, step)
        glad *= 1f - ease(0.75f, step)
        sorry *= 1f - ease(0.6f, step)

        val aim = aimFor(act, task, mood, t)
        // The head comes after the eyes, and only part of the way; the eyes give back what the head has turned.
        val steady = if (still) 0f else 1f
        val breath = sin(t * 1.65f)
        val nodding = nod * sin(nodClock * 9.5f).coerceAtLeast(-0.35f)
        pose.yaw = yaw.to((aim.yaw + lookX * aim.follow + 0.30f * shake * sin(nodClock * 13f)) * steady, step)
        pose.pitch = pitch.to((aim.pitch + lookY * aim.follow * 0.55f + 0.20f * nodding + 0.085f * accent + 0.008f * breath) * steady, step)
        pose.roll = roll.to((aim.roll + 0.02f * sin(t * 0.43f)) * steady, step)
        pose.lean = lean.to(aim.lean + 0.25f * accent, step) * steady
        pose.gazeX = eyeX.to((lookX - pose.yaw * 0.55f).coerceIn(-1f, 1f) * steady, step)
        pose.gazeY = eyeY.to((lookY - pose.pitch * 0.55f).coerceIn(-1f, 1f) * steady, step)

        pose.brow = brow.to(aim.brow + 0.55f * browAccent + 0.35f * glad - 0.25f * sorry, step)
        pose.browTilt = browTilt.to(aim.browTilt + 0.8f * sorry, step)
        pose.smile = smile.to(aim.smile + 0.4f * glad - 0.75f * sorry, step)
        pose.joy = joy.to(maxOf(aim.joy, 0.85f * glad - 0.25f), step).coerceIn(0f, 1f)
        pose.skew = skew.to(aim.skew, step)
        pose.busy = busy.to(aim.busy, step).coerceIn(0f, 1f)
        pose.glow = glow.to(
            when (act) {
                AgentPresence.Speaking -> 0.35f + 0.65f * open
                AgentPresence.Listening -> 0.25f + 0.5f * heard
                else -> 0.15f + 0.4f * aim.busy + 0.5f * glad
            },
            step,
        ).coerceIn(0f, 1f)
        // The jaw pulls the face a little longer; an accent settles it.
        pose.squash = squash.to((0.035f * accent - 0.022f * open) * steady, step)
        pose.lift = (0.014f * breath + 0.02f * glad) * steady

        arms(act, task, t, steady, step)
        lips(mouth ?: MouthShape.Closed, step)
        lids(aim.wide, act, step)
    }

    /**
     * The arms say what the face says: they mark the strong syllables in turn, reach for the keys, hold the
     * phone, cup an ear, prop the chin while it thinks, go up when a task is done and drop when one fails.
     */
    private fun arms(act: AgentPresence, task: AgentTask, t: Float, steady: Float, step: Float) {
        val breath = 2f * sin(t * 1.65f)
        val quick = sin(t * 17f)
        var left = 14f + breath
        var right = 14f + breath
        when (act) {
            AgentPresence.Speaking -> {
                val swing = 34f * accent
                left = 18f + breath + if (beat % 3 != 1) swing else 0f
                right = 18f + breath + if (beat % 3 != 0) swing else 0f
            }
            AgentPresence.Listening -> right = 148f + 5f * heard * quick
            AgentPresence.Waiting -> right = 132f + 16f * sin(t * 7.5f) * (0.5f + 0.5f * sin(t * 0.9f)).coerceAtLeast(0f)
            AgentPresence.Thinking -> { right = -82f + 3f * sin(t * 1.9f); left = 8f + breath }
            AgentPresence.Writing -> { right = -52f + 7f * sin(t * 11f); left = -30f }
            AgentPresence.Working -> when (task) {
                AgentTask.Typing -> { left = -48f + 9f * quick; right = -48f - 9f * quick }
                AgentTask.Phone -> { right = -66f + 3f * sin(t * 9f).coerceAtLeast(0f); left = -34f }
                AgentTask.Searching -> { right = 150f + 3f * sin(t * 2.2f); left = 18f }
                AgentTask.Reading -> { left = -44f; right = -44f + 6f * sin(t * 1.3f) }
                AgentTask.Recalling -> { right = -82f + 4f * sin(t * 6f); left = 10f }
                AgentTask.Planning -> { right = -40f + 14f * nod; left = -36f }
                AgentTask.General -> { left = -36f + 8f * sin(t * 6f); right = -36f - 8f * sin(t * 6f) }
            }
            AgentPresence.Idle -> Unit
        }
        val up = (glad * 1.35f - 0.35f).coerceIn(0f, 1f)
        left += (158f + 9f * sin(t * 14f) - left) * up
        right += (158f - 9f * sin(t * 14f) - right) * up
        left -= 10f * sorry
        right -= 10f * sorry
        pose.armLeft = 14f + (armLeft.to(left, step) - 14f) * steady
        pose.armRight = 14f + (armRight.to(right, step) - 14f) * steady
    }

    /** What has just happened to the agent: a task handed over, one done, a step that failed. */
    private fun react(act: AgentPresence, setbacks: Int) {
        val working = act == AgentPresence.Thinking || act == AgentPresence.Working || act == AgentPresence.Writing
        val wasWorking = lastAct == AgentPresence.Thinking || lastAct == AgentPresence.Working || lastAct == AgentPresence.Writing
        if (setbacks > lastSetbacks) {
            shake = 1f
            sorry = 1f
            nodClock = 0f
            lookAt(0f, 0f, 0.8f)
        } else if (working && !wasWorking) {
            // "Got it": a short nod to the person before the eyes go to the work.
            nod = 0.8f
            nodClock = 0f
            lookAt(0f, 0f, 0.55f)
        } else if (wasWorking && act == AgentPresence.Idle) {
            nod = 0.9f
            nodClock = 0f
            glad = if (setbacks == 0) 1f else 0.4f
            lookAt(0f, 0f, 1.6f)
        } else if (act == AgentPresence.Waiting && lastAct != AgentPresence.Waiting) {
            lookAt(0f, 0f, 2f)
        } else if (act != lastAct) {
            restIn = minOf(restIn, 0.15f)
        }
        lastAct = act
        lastSetbacks = setbacks
    }

    /** The rhythm of speech, from the mouth alone: phrases between pauses, and the syllables that stand out. */
    private fun speech(open: Float, step: Float) {
        sinceAccent += step
        if (open < 0.06f) {
            quiet += step
        } else {
            if (quiet > 0.22f) {
                // A new phrase: a breath, a new posture, and often a look away while the words are found.
                phraseYaw = (random.nextFloat() - 0.5f) * 0.40f
                phrasePitch = -0.05f + (random.nextFloat() - 0.5f) * 0.10f
                phraseRoll = (random.nextFloat() - 0.5f) * 0.17f
                browAccent = maxOf(browAccent, 0.5f)
                if (random.nextFloat() < 0.45f) lookAt((random.nextFloat() - 0.5f) * 1.1f, -0.15f + random.nextFloat() * 0.45f, 0.35f + random.nextFloat() * 0.4f)
            }
            quiet = 0f
        }
        // The end of a phrase is where people blink, and look back at who they talk to.
        if (quiet in 0.16f..0.16f + step && random.nextFloat() < 0.6f) {
            blink()
            lookAt(0f, 0f, 0.9f)
        }
        if (open > level + 0.30f && sinceAccent > 0.28f) {
            accent = 0.55f + 0.45f * random.nextFloat()
            beat++
            if (random.nextFloat() < 0.35f) browAccent = 0.5f + 0.5f * random.nextFloat()
            sinceAccent = 0f
        }
        level += (open - level) * ease(if (open > level) 9f else 3.5f, step)
    }

    /** Following what the person says: a nod when they pause, and a small one now and then while they go on. */
    private fun attention(listening: Float, step: Float) {
        val before = heard
        heard += (listening - heard) * ease(if (listening > heard) 9f else 1.8f, step)
        listenIn -= step * (if (heard > 0.25f) 1f else 0.2f)
        val paused = before >= 0.22f && heard < 0.22f
        if (paused || listenIn <= 0f) {
            nod = if (paused) 0.9f else 0.5f
            nodClock = 0f
            if (random.nextFloat() < 0.4f) browAccent = 0.7f
            listenIn = 2.6f + random.nextFloat() * 2.8f
        }
    }

    /** The next point for the eyes, by what is being done. */
    private fun lookElsewhere(act: AgentPresence, task: AgentTask) {
        fun spread(wide: Float) = (random.nextFloat() - 0.5f) * 2f * wide
        when (act) {
            AgentPresence.Idle ->
                // Mostly with the person, with a look around now and then.
                if (random.nextFloat() < 0.38f) lookAt(spread(0.7f), spread(0.4f), 0.45f + random.nextFloat() * 0.9f)
                else lookAt(spread(0.05f), spread(0.05f), 1.2f + random.nextFloat() * 2.4f)
            AgentPresence.Listening, AgentPresence.Waiting -> lookAt(spread(0.07f), spread(0.06f), 0.7f + random.nextFloat() * 1.6f)
            AgentPresence.Speaking -> lookAt(spread(0.07f), spread(0.06f), 0.5f + random.nextFloat() * 1.2f)
            AgentPresence.Thinking -> lookAt(side * (0.45f + random.nextFloat() * 0.35f), -0.45f - random.nextFloat() * 0.4f, 0.5f + random.nextFloat() * 1.1f)
            AgentPresence.Writing -> reading(height = 0.30f, hold = 0.16f)
            AgentPresence.Working -> when (task) {
                AgentTask.Searching -> {
                    // From one thing to the next, far apart, quickly.
                    val x = if (lookX > 0f) -0.35f - random.nextFloat() * 0.6f else 0.35f + random.nextFloat() * 0.6f
                    lookAt(x, spread(0.55f), 0.20f + random.nextFloat() * 0.30f)
                }
                AgentTask.Reading -> reading(height = 0.05f, hold = 0.19f)
                AgentTask.Typing ->
                    // On the keys, with a look up at what came out.
                    if (random.nextFloat() < 0.25f) lookAt(spread(0.25f), -0.10f, 0.45f + random.nextFloat() * 0.4f)
                    else lookAt(spread(0.50f), 0.60f + random.nextFloat() * 0.2f, 0.18f + random.nextFloat() * 0.3f)
                AgentTask.Phone -> lookAt(0.30f + spread(0.22f), 0.55f + spread(0.22f), 0.25f + random.nextFloat() * 0.45f)
                AgentTask.Recalling -> lookAt(-0.55f + spread(0.2f), -0.65f + spread(0.15f), 0.6f + random.nextFloat() * 0.9f)
                AgentTask.Planning -> {
                    // Down a list, with a nod at each line.
                    readLine = (readLine + 1) % 4
                    lookAt(-0.25f + spread(0.08f), -0.35f + 0.3f * readLine, 0.55f)
                    nod = 0.35f
                    nodClock = 0f
                }
                AgentTask.General -> lookAt(spread(0.7f), 0.25f + spread(0.3f), 0.3f + random.nextFloat() * 0.5f)
            }
        }
    }

    /** Along a line in four or five steps, then back to the start of the next, and up again after the last. */
    private fun reading(height: Float, hold: Float) {
        readAt++
        if (readAt > 4) {
            readAt = 0
            readLine = (readLine + 1) % 4
        }
        lookAt(-0.62f + 0.31f * readAt + (random.nextFloat() - 0.5f) * 0.08f, height + 0.13f * readLine, hold + random.nextFloat() * 0.12f)
    }

    private fun lookAt(x: Float, y: Float, rest: Float) {
        val far = abs(x - lookX) + abs(y - lookY)
        lookX = x
        lookY = y
        restIn = rest
        // A large jump of the eyes often takes a blink with it.
        if (far > 0.75f && blinkAt < 0f && blinkIn > 0.25f && random.nextFloat() < 0.30f) blink()
    }

    private fun aimFor(act: AgentPresence, task: AgentTask, mood: VoiceMood, t: Float): Aim {
        val sway = sin(t * 0.55f)
        return when (act) {
            AgentPresence.Idle -> Aim(yaw = 0.06f * sway, roll = 0.03f * sin(t * 0.33f), smile = 0.55f, follow = 0.26f)
            AgentPresence.Listening -> Aim(pitch = 0.03f + 0.05f * heard, roll = 0.11f * side, brow = 0.25f + 0.35f * heard, smile = 0.5f, wide = 1.08f, lean = 0.9f, follow = 0.2f)
            AgentPresence.Waiting -> Aim(pitch = -0.05f, roll = 0.14f * side, brow = 0.75f, smile = 0.45f, wide = 1.12f, lean = 0.7f, follow = 0.2f, skew = 0.25f)
            AgentPresence.Thinking -> Aim(roll = 0.07f * side, pitch = -0.04f, brow = 0.30f, browTilt = 0.12f, smile = 0.12f, wide = 0.95f, busy = 0.7f, lean = -0.6f, follow = 0.34f, skew = 0.5f * side)
            AgentPresence.Writing -> Aim(pitch = 0.10f, brow = 0.02f, smile = 0.45f, wide = 0.96f, busy = 0.2f, lean = 0.2f, follow = 0.16f)
            AgentPresence.Working -> when (task) {
                AgentTask.Searching -> Aim(brow = 0.10f, browTilt = -0.25f, smile = 0.25f, wide = 0.88f, busy = 0.5f, lean = 1f, follow = 0.40f)
                AgentTask.Reading -> Aim(pitch = 0.07f, brow = -0.15f, browTilt = -0.2f, smile = 0.28f, wide = 0.88f, busy = 0.3f, lean = 0.8f, follow = 0.13f)
                AgentTask.Typing -> Aim(pitch = 0.10f + 0.012f * sin(t * 21f), brow = -0.25f, browTilt = -0.35f, smile = 0.25f, wide = 0.95f, busy = 0.5f, lean = 0.4f, follow = 0.22f)
                AgentTask.Phone -> Aim(yaw = 0.10f, pitch = 0.08f, roll = 0.06f, brow = 0.05f, smile = 0.4f, wide = 0.98f, busy = 0.3f, lean = 0.3f, follow = 0.25f)
                AgentTask.Recalling -> Aim(pitch = -0.05f, roll = -0.09f, brow = 0.45f, browTilt = 0.1f, smile = 0.2f, wide = 0.92f, busy = 0.6f, lean = -0.5f, follow = 0.32f, skew = -0.4f)
                AgentTask.Planning -> Aim(brow = 0.1f, smile = 0.35f, wide = 0.95f, busy = 0.4f, lean = 0.3f, follow = 0.22f)
                AgentTask.General -> Aim(brow = -0.20f, browTilt = -0.35f, smile = 0.22f, wide = 0.88f, busy = 1f, lean = 0.4f, follow = 0.28f)
            }
            AgentPresence.Speaking -> Aim(
                yaw = phraseYaw + 0.03f * sway,
                pitch = phrasePitch - 0.08f * mood.curious + 0.07f * mood.concern,
                roll = phraseRoll + 0.10f * mood.curious * side - 0.05f * mood.concern,
                brow = 0.12f + 0.55f * mood.curious + 0.25f * mood.joy,
                browTilt = 0.95f * mood.concern,
                smile = 0.42f + 0.5f * mood.joy - 0.85f * mood.concern,
                joy = 0.95f * mood.joy,
                wide = 1f + 0.08f * mood.curious - 0.08f * mood.concern,
                lean = 0.35f + 0.3f * mood.joy,
                follow = 0.16f,
                skew = 0.2f * side,
            )
        }
    }

    /**
     * Lips. They open fast and close faster when they must meet, or "m" and "p" would never be seen; the
     * corners and the rounding take longer, so neighbouring sounds run into each other.
     */
    private fun lips(target: MouthShape, step: Float) {
        val now = pose.mouth
        val closing = if (target.open < 0.05f) 46f else 24f
        pose.mouth = MouthShape(
            follow(now.open, target.open, 34f, closing, step),
            follow(now.wide, target.wide, 16f, 13f, step),
            follow(now.round, target.round, 17f, 14f, step),
            follow(now.teeth, target.teeth, 28f, 20f, step),
            follow(now.tongue, target.tongue, 26f, 20f, step),
        )
    }

    private fun blink() {
        blinkAt = 0f
        blinkLength = 0.85f + random.nextFloat() * 0.4f
    }

    private fun lids(wide: Float, act: AgentPresence, step: Float) {
        blinkIn -= step
        if (blinkIn <= 0f) {
            if (blinkAt < 0f) blink()
            // Sometimes twice in a row; less often while it listens or reads closely.
            val attentive = act == AgentPresence.Listening || act == AgentPresence.Working
            blinkIn = if (random.nextFloat() < 0.15f) 0.32f else 2.2f + random.nextFloat() * (if (attentive) 4.5f else 3.2f)
        }
        var shut = 1f
        if (blinkAt >= 0f) {
            blinkAt += step / blinkLength
            // Down quickly, up more slowly.
            shut = when {
                blinkAt < 0.07f -> 1f - blinkAt / 0.07f
                blinkAt < 0.10f -> 0f
                blinkAt < 0.26f -> ((blinkAt - 0.10f) / 0.16f).let { it * (2f - it) }
                else -> 1f.also { blinkAt = -1f }
            }
        }
        // The upper lid goes with the eye: lower when it looks down, higher when it looks up.
        val open = lidAim.to(wide - 0.20f * pose.gazeY.coerceAtLeast(0f) + 0.07f * (-pose.gazeY).coerceAtLeast(0f), step)
        pose.eyeLeft = open * shut
        pose.eyeRight = open * shut * (1f - 0.05f * abs(pose.skew))
    }

    private class Aim(
        val yaw: Float = 0f,
        val pitch: Float = 0f,
        val roll: Float = 0f,
        val brow: Float = 0.1f,
        val browTilt: Float = 0f,
        val smile: Float = 0.5f,
        val joy: Float = 0f,
        val wide: Float = 1f,
        val busy: Float = 0f,
        /** Leaning in, or back. */
        val lean: Float = 0f,
        /** How much of the way the head goes after the eyes. */
        val follow: Float = 0.25f,
        val skew: Float = 0f,
    )

    /** A value drawn to its target like a weight on a spring; [damping] under 1 lets it overshoot a little. */
    private class Spring(private val stiffness: Float, private val damping: Float = 1f, start: Float = 0f) {
        private var value = start
        private var speed = 0f

        fun to(target: Float, dt: Float): Float {
            // Small steps keep a stiff spring steady when a frame is late.
            var left = dt
            while (left > 0f) {
                val h = minOf(left, 0.005f)
                speed += ((target - value) * stiffness - speed * 2f * damping * kotlin.math.sqrt(stiffness)) * h
                value += speed * h
                left -= h
            }
            return value
        }
    }

    private fun ease(rate: Float, dt: Float) = 1f - exp(-rate * dt)

    private fun follow(from: Float, to: Float, up: Float, down: Float, dt: Float) = from + (to - from) * ease(if (to > from) up else down, dt)
}
