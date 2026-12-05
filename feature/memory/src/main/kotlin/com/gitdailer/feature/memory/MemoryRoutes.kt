package com.gitdailer.feature.memory

import android.net.Uri
import com.gitdailer.data.memory.ContactKeys
import com.gitdailer.data.memory.Source

/** Navigation routes for the conversation memory screens; the app's NavHost registers them. */
object MemoryRoutes {
    const val HOME = "memory"
    const val CONVERSATION = "memory/c/{id}?at={at}"
    const val RECORDER = "memory/record?source={source}&key={key}&name={name}&number={number}"
    const val ASK = "memory/ask"
    const val CONTACT = "memory/contact?key={key}&name={name}"
    const val SETTINGS = "memory/settings"
    const val IMPORT = "memory/import?uri={uri}"

    fun conversation(id: Long, atMs: Long = 0) = "memory/c/$id?at=$atMs"
    fun recorder(source: Source = Source.VOICE_NOTE, lookupKey: String? = null, name: String? = null, number: String? = null) =
        "memory/record?source=${source.name}&key=${enc(ContactKeys.of(lookupKey, number))}&name=${enc(name)}&number=${enc(number)}"
    fun contact(lookupKey: String?, number: String?, name: String?): String? =
        ContactKeys.of(lookupKey, number)?.let { "memory/contact?key=${enc(it)}&name=${enc(name)}" }
    fun import(uri: String) = "memory/import?uri=${enc(uri)}"

    private fun enc(s: String?) = Uri.encode(s.orEmpty())
}
