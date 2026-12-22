package com.komgareader.app.ui.reader

/** Einmalige Warnung des Readers an den UI-Host (wird als Snackbar gerendert). */
enum class ReaderNotice {
    /** Vorwärts-Versuch an der letzten Seite, aber die Serie hat kein nächstes Buch. */
    NO_NEXT_BOOK,

    /** Rückwärts-Versuch an der ersten Seite, aber die Serie hat kein vorheriges Buch. */
    NO_PREVIOUS_BOOK,
}
