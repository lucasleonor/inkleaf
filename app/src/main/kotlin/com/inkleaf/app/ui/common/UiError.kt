package com.inkleaf.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.Strings
import com.inkleaf.domain.render.DocumentOpenException
import java.io.FileNotFoundException
import java.io.IOException

/** Semantic Error for user-friendly Messages. */
enum class ErrorKind { NO_CONNECTION, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, SERVER, FILE_ERROR, UNKNOWN }

/** Clear Class + raw technical Detail (e.g. "HTTP 401 Unauthorized"). */
data class UiError(val kind: ErrorKind, val detail: String)

private val HTTP_CODE = Regex("""HTTP (\d{3})""")

/**
 * Forms a Throwable from a [UiError]. `app` has no Retrofit-Dependency, therefore:
 * IO-Error (also in the cause-Kette) = no Connection; HTTP-Status becomes out the (Retrofit-)
 * Message parsed. [UiError.detail] carries the raw Message for the Diagnose-Row.
 */
fun uiErrorOf(t: Throwable?): UiError {
    if (t == null) return UiError(ErrorKind.UNKNOWN, "")
    val detail = t.message?.takeIf { it.isNotBlank() } ?: (t::class.simpleName ?: "Error")
    val code = HTTP_CODE.find(t.message ?: "")?.groupValues?.get(1)?.toIntOrNull()
    val kind = when {
        code == 401 -> ErrorKind.UNAUTHORIZED
        code == 403 -> ErrorKind.FORBIDDEN
        code == 404 -> ErrorKind.NOT_FOUND
        code != null && code >= 500 -> ErrorKind.SERVER
        code != null -> ErrorKind.UNKNOWN // other 4xx
        // DocumentOpenException wraps local-file open failures and its cause chain can also
        // contain a FileNotFoundException  -  the more specific wrapper must match first,
        // otherwise a vanished local download is reported as NOT_FOUND instead of FILE_ERROR.
        hasCause(t) { it is DocumentOpenException } -> ErrorKind.FILE_ERROR
        // FileNotFoundException is an IOException  -  check it before the connection-error branch.
        hasCause(t) { it is FileNotFoundException } -> ErrorKind.NOT_FOUND
        isConnectionError(t) -> ErrorKind.NO_CONNECTION
        else -> ErrorKind.UNKNOWN
    }
    return UiError(kind, detail)
}

private fun isConnectionError(t: Throwable): Boolean =
    generateSequence(t) { it.cause }.any { it is IOException }

private fun hasCause(t: Throwable, predicate: (Throwable) -> Boolean): Boolean =
    generateSequence(t) { it.cause }.any(predicate)

/** Localized, clear Message for the [ErrorKind]  -  without Compose (e.g. for Snackbars). */
fun ErrorKind.label(s: Strings): String =
    when (this) {
        ErrorKind.NO_CONNECTION -> s.errorNoConnection
        ErrorKind.UNAUTHORIZED -> s.errorUnauthorized
        ErrorKind.FORBIDDEN -> s.errorForbidden
        ErrorKind.NOT_FOUND -> s.errorNotFound
        ErrorKind.SERVER -> s.errorServer
        ErrorKind.FILE_ERROR -> s.errorFileError
        ErrorKind.UNKNOWN -> s.errorUnknown
    }

/** Single-line Snackbar-Message: clear Message + raw Code in Brackets, that present. */
fun UiError.snackbar(s: Strings): String =
    if (detail.isNotBlank()) "${kind.label(s)} ($detail)" else kind.label(s)

/** Localized, clear Message for the [ErrorKind]. */
@Composable
fun ErrorKind.label(): String {
    val s = LocalStrings.current
    return when (this) {
        ErrorKind.NO_CONNECTION -> s.errorNoConnection
        ErrorKind.UNAUTHORIZED -> s.errorUnauthorized
        ErrorKind.FORBIDDEN -> s.errorForbidden
        ErrorKind.NOT_FOUND -> s.errorNotFound
        ErrorKind.SERVER -> s.errorServer
        ErrorKind.FILE_ERROR -> s.errorFileError
        ErrorKind.UNKNOWN -> s.errorUnknown
    }
}

/**
 * Two-line Error: clear Message big, raw Detail small/dimmed below.
 * E-Ink: dimmed Detail over `onSurfaceVariant` + `bodySmall`, no Animation.
 */
@Composable
fun UiErrorText(error: UiError, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(error.kind.label(), textAlign = TextAlign.Center)
        if (error.detail.isNotBlank()) {
            Text(
                error.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
