package com.example.audio

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.util.UUID

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Configures Firebase App Check for Firebase AI Logic before UI rendering or any AI call.
 * Uses synchronous .commit() in debug builds so the debug secret is persisted prior to
 * DebugAppCheckProviderFactory initialization.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val firebaseApp = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
        if (firebaseApp == null) {
            Log.e(
                TAG,
                "FirebaseApp failed to initialize. Ensure app/google-services.json is present in this build.",
            )
            return
        }

        if (BuildConfig.DEBUG) {
            val persistenceKey = firebaseApp.persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE,
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured.")
            } else {
                if (prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()) {
                    val generated = UUID.randomUUID().toString()
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, generated)
                        .commit()
                    Log.d(TAG, "Generated local App Check debug secret for debug build.")
                }
                Log.w(TAG, "No App Check debug token in launch intent.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Returns the device's persisted Firebase App Check debug token in debug builds so users
 * testing a sideloaded debug APK can register it in Firebase Console without USB/Logcat.
 * Always returns null in release builds.
 */
fun getOrCreateDebugAppCheckToken(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    return runCatching {
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        } ?: return null
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE,
        )
        val existing = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
        if (!existing.isNullOrEmpty()) {
            existing
        } else {
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(DEBUG_SECRET_KEY, created).commit()
            created
        }
    }.getOrNull()
}

/** Result of attempting to store a Firebase App Check debug token. */
enum class DebugTokenSaveResult {
    SAVED,
    INVALID_UUID,
    FIREBASE_NOT_CONFIGURED,
}

/** True when google-services.json was compiled into this APK's string resources. */
fun hasGoogleServicesConfig(context: Context): Boolean =
    context.resources.getIdentifier("google_app_id", "string", context.packageName) != 0

/**
 * Stores a user-supplied UUID debug token (for example, created with "Generate token" in
 * Firebase Console) synchronously in debug builds. App restart applies it cleanly.
 */
fun saveDebugAppCheckToken(context: Context, rawToken: String): DebugTokenSaveResult {
    if (!BuildConfig.DEBUG) return DebugTokenSaveResult.FIREBASE_NOT_CONFIGURED
    val cleaned = rawToken.trim()
    val isValidUuid = runCatching { UUID.fromString(cleaned) }.isSuccess
    if (!isValidUuid) return DebugTokenSaveResult.INVALID_UUID
    if (!hasGoogleServicesConfig(context)) return DebugTokenSaveResult.FIREBASE_NOT_CONFIGURED
    val app = runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
    }.getOrNull() ?: return DebugTokenSaveResult.FIREBASE_NOT_CONFIGURED
    val saved = runCatching {
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE,
        )
        prefs.edit().putString(DEBUG_SECRET_KEY, cleaned).commit()
    }.getOrDefault(false)
    return if (saved) DebugTokenSaveResult.SAVED else DebugTokenSaveResult.FIREBASE_NOT_CONFIGURED
}
