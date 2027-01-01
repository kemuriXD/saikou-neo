package ani.saikou.neo.shared.account

/**
 * How the AniList sign-in on this TV stands, for Settings > Connections (#780). [waiting] is how many shows have changes
 * that haven't reached AniList.
 */
public data class SignInCheck(
    val standing: SignInStanding,
    val waiting: Int = 0,
)

public enum class SignInStanding {
    /** AniList took the sign-in. */
    WORKS,

    /** It ran out, or AniList refuses it, so only signing in again helps. */
    ENDED,

    /** AniList didn't answer, which says nothing about the sign-in. */
    NO_ANSWER,
}
