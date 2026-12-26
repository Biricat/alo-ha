package app.marumaru.ui.state

/** How long the view model waits for things, in one place. */
object Timing {
    /** Typing in the custom-feed editor settles this long before the preview reloads. */
    const val PREVIEW_SETTLE_MS = 400L
    /** A page shows what arrived within this window together, so it doesn't fill in one source at a time. */
    const val GATHER_MS = 1_000L
    /** After the first answer to an empty feed, how long the others get before it shows. */
    const val CATCH_UP_MS = 1_200L
    /** How often a page checks whether its first source has answered. */
    const val FIRST_ANSWER_POLL_MS = 50L
    /** Pictures at the top of a page get this long to be checked before the page shows. */
    const val TOP_PICTURES_MS = 1_500L
    /** Background work waits at most this long for the first screen of posts. */
    const val FIRST_SCREEN_MS = 8_000L
    /** Checked pictures land together this often. */
    const val LAND_MS = 150L
    /** A picture that couldn't be checked is tried again after this long. */
    const val CHECK_AGAIN_MS = 4_000L
    /** Translations before a page shows: at most this long. */
    const val PRETRANSLATE_MS = 2_000L
    /** Wait after a translation before writing them all to disk. */
    const val SAVE_DELAY_MS = 3_000L
    /** Comment rules: first check after the app has started, then this often while it's open. */
    const val GUARD_FIRST_MS = 5_000L
    const val GUARD_EVERY_MS = 120_000L
    /** Each account's blocks and mutes are read again this often. */
    const val BLOCK_SYNC_EVERY_MS = 30 * 60_000L
}
