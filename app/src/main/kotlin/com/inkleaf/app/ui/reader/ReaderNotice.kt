package com.inkleaf.app.ui.reader

/** One-time Warning the Readers to the UI-Host (becomes as Snackbar rendered). */
enum class ReaderNotice {
    /** Forward-Attempt to the last Page, but the Series has no next Book. */
    NO_NEXT_BOOK,

    /** Backward-Attempt to the first Page, but the Series has no previous Book. */
    NO_PREVIOUS_BOOK,
}
