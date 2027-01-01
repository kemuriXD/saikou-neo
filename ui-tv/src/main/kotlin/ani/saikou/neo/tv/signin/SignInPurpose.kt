package ani.saikou.neo.tv.signin

/**
 * Why the pairing screen was opened, which picks its words. The pairing is the same either way: the phone pairs and sends
 * its AniList account.
 */
enum class SignInPurpose {
    /** Sign in, from Profile or Settings > Connections. */
    SignIn,

    /** Pair a phone, from Paired phones or a bug report. */
    PairPhone,
}
