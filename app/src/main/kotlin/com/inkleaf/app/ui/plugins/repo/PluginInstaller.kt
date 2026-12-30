package com.inkleaf.app.ui.plugins.repo

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.inkleaf.app.data.ApkSessionInstaller
import com.inkleaf.app.data.ApkSessionResult
import com.inkleaf.data.plugin.repo.fingerprintMatches
import com.inkleaf.plugin.host.PluginSignature
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Result of an install attempt (for the UI). */
sealed interface InstallResult {
    data object SessionStarted : InstallResult       // OS dialog running; final state via tab re-scan
    data object FingerprintMismatch : InstallResult
    data object Failed : InstallResult
}

/**
 * Verifies the signature of a downloaded APK against the expected fingerprint and then starts
 * a [PackageInstaller] session (the OS shows the install dialog). NEVER reads plugin code.
 * Security gate: without a fingerprint match nothing is installed and the file is deleted.
 */
class PluginInstaller @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val apkSession: ApkSessionInstaller,
) {
    /** SHA-256 of the signature certificate of a not-yet-installed APK file (API 28+). */
    private fun apkCertSha256(apk: File): String? = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } ?: return null
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        PluginSignature.sha256(cert.toByteArray())
    }.getOrNull()

    /**
     * Verifies [apk] against [expectedFingerprint]; on match → commit a PackageInstaller session
     * (OS dialog). On mismatch/error [apk] is deleted.
     */
    suspend fun verifyAndInstall(apk: File, expectedFingerprint: String): InstallResult =
        withContext(Dispatchers.IO) {
            val actual = apkCertSha256(apk)
            if (actual == null || !fingerprintMatches(expectedFingerprint, actual)) {
                apk.delete()
                return@withContext if (actual == null) InstallResult.Failed else InstallResult.FingerprintMismatch
            }
            // Fingerprint matches → commit via the shared session mechanics (OS dialog).
            when (apkSession.commit(apk)) {
                ApkSessionResult.STARTED -> InstallResult.SessionStarted
                ApkSessionResult.FAILED -> { apk.delete(); InstallResult.Failed }
            }
        }
}
