package com.inkleaf.data.security

/** Secure storage for secrets (API keys and passwords). Implementation Keystore-backed. */
interface CredentialStore {
    fun getApiKey(): String?
    fun setApiKey(value: String)
    fun getPassword(): String?
    fun setPassword(value: String)
    fun clear()
}
