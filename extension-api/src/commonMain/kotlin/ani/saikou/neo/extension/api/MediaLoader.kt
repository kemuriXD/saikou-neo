package ani.saikou.neo.extension.api

/**
 * Fetches media for the player when plain HTTP with headers isn't enough. The
 * player calls it on its own loading thread, so it may block. To stop a load,
 * the player interrupts that thread, then calls [MediaResponse.close] on it once
 * [MediaResponse.read] returns. Reads should give up when interrupted or after a
 * timeout, or a stalled one holds the thread until it does.
 *
 * A loader doesn't have to serve every request. Return [MediaResponse.PASS_ON] and the
 * app loads that request itself, over its own HTTP client with the stream's headers and
 * the request's range. A source can then change one file of a stream, such as its
 * playlist, and leave the rest to the app.
 */
public fun interface MediaLoader {
    public fun open(request: MediaRequest): MediaResponse
}

public data class MediaRequest(
    val url: String,
    /** The stream's headers, plus any the player adds, such as Range. */
    val headers: Map<String, String>,
    /** The byte to start from. */
    val position: Long,
    /** How many bytes the player wants, or null for the rest. */
    val length: Long?,
) {
    /** Leaves out header values, which often hold cookies or tokens. */
    override fun toString(): String = "MediaRequest(url=$url, headers=${headers.keys}, position=$position, length=$length)"
}

public interface MediaResponse {
    /** Bytes left from the requested position, if known. */
    public val length: Long?

    /**
     * Reads up to [length] bytes into [buffer] at [offset]. Blocks until at least
     * one byte is ready, so it returns how many were read, never 0, or [END].
     */
    public fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    /** Frees the connection. It can be called more than once. */
    public fun close()

    public companion object {
        /**
         * Return this from [MediaLoader.open] to leave the request to the app. It has no
         * bytes: the app never reads or closes it, and a source shouldn't either.
         * Needs API version 5 or later.
         */
        public val PASS_ON: MediaResponse =
            object : MediaResponse {
                override val length: Long? = null

                override fun read(
                    buffer: ByteArray,
                    offset: Int,
                    length: Int,
                ): Int = throw IllegalStateException("A passed-on request has no bytes")

                override fun close() = Unit

                override fun toString(): String = "MediaResponse.PASS_ON"
            }

        /** Returned by [read] when there's nothing left. */
        public const val END: Int = -1
    }
}
