package ani.saikou.neo.shared.account

/** One episode watched, as the tests' sync (whose clock reads 1_800_000_000) queues it. */
@Suppress("ktlint:standard:function-naming", "FunctionName")
fun PendingProgress(
    animeId: Int,
    episode: Int,
    userId: Int,
    madeAt: Long = 1_800_000_000,
) = AniListPending(animeId, userId, listOf(MalChange.Watched(episode)), madeAt)
