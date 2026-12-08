package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.settings.Rewind

/**
 * A place to carry on from. Every screen shows [stoppedAtMs], where the episode stopped, as Details and the resume
 * question do. The player starts at [startsAtMs], which is a little before it when resuming rewinds (#768).
 */
public data class ResumePoint(
    val stoppedAtMs: Long,
    val startsAtMs: Long = stoppedAtMs,
) {
    /** Whether it starts before where it stopped, so the screen says so rather than giving a time it doesn't start at. */
    public val rewound: Boolean get() = startsAtMs < stoppedAtMs

    public companion object {
        /** Resuming from [stoppedAtMs], [rewind] before it but never before the start. */
        public fun resuming(
            stoppedAtMs: Long,
            rewind: Rewind,
        ): ResumePoint = ResumePoint(stoppedAtMs, (stoppedAtMs - rewind.seconds * 1000L).coerceAtLeast(0))
    }
}
