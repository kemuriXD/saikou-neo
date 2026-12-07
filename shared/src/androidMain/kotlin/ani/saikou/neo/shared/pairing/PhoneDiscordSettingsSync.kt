package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.discord.status.DiscordSettingsSync

private val made = Any()

@Volatile
private var phoneSync: DiscordSettingsSync? = null

/**
 * The phone's one [DiscordSettingsSync]. The status page and Connect to a TV both use this, so they agree on which TVs
 * have the latest settings.
 */
public fun phoneDiscordSettingsSync(context: Context): DiscordSettingsSync =
    phoneSync ?: synchronized(made) {
        phoneSync ?: discordSettingsSync(context.applicationContext).also { phoneSync = it }
    }

/** Your TVs' names by ID, in the order Your TVs lists them. Blocks while it reads. */
public fun yourTvNames(context: Context): Map<String, String> =
    PrefsPairedTvStore(context.applicationContext).readTvs().associate { it.id to it.name }
