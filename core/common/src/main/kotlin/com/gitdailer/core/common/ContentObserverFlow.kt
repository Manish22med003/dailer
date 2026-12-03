package com.gitdailer.core.common

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * Emits once immediately and then whenever [uri] changes. Registration failures (e.g. a
 * provider that is missing on an OEM build or a revoked permission) degrade to a single emission
 * instead of crashing.
 */
fun ContentResolver.observe(uri: Uri, notifyForDescendants: Boolean = true): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { trySend(Unit) }
    }
    val registered = runCatching { registerContentObserver(uri, notifyForDescendants, observer) }.isSuccess
    trySend(Unit)
    awaitClose { if (registered) runCatching { unregisterContentObserver(observer) } }
}.conflate()
