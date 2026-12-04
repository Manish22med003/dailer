package com.gitdailer.phone.play

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/** Made-up people for store screenshots only. No real contacts. */
internal object Demo {
    data class Person(val id: Long, val name: String, val number: String, val starred: Boolean = false) {
        val lookup = "demo-$id"
        val normalized = "+" + number.filter(Char::isDigit)
    }

    val people = listOf(
        Person(1, "Asha Rao", "+91 98765 01234"),
        Person(2, "Vikram Shah", "+91 98201 04567", starred = true),
        Person(3, "Priya Nair", "+91 99870 02345", starred = true),
        Person(4, "Rahul Mehta", "+91 98111 03456"),
        Person(5, "Neha Kapoor", "+91 97690 05678", starred = true),
        Person(6, "Arjun Iyer", "+91 98450 06789"),
        Person(7, "Meera Joshi", "+91 99300 07890"),
        Person(8, "Karan Singh", "+91 98190 08901"),
        Person(9, "Dr. Sana Khan", "+91 98330 09012"),
        Person(10, "Office Reception", "+91 22 4000 0100"),
    )

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN

    /** (person index or null for an unknown number, type, minutes ago, duration seconds). */
    private val log = listOf(
        Triple(0, Calls.INCOMING_TYPE, 12L) to 312L,
        Triple(1, Calls.OUTGOING_TYPE, 55L) to 95L,
        Triple(-1, Calls.MISSED_TYPE, 80L) to 0L,
        Triple(2, Calls.MISSED_TYPE, 130L) to 0L,
        Triple(2, Calls.OUTGOING_TYPE, 135L) to 640L,
        Triple(4, Calls.INCOMING_TYPE, 5 * 60L) to 1310L,
        Triple(3, Calls.OUTGOING_TYPE, 7 * 60L) to 48L,
        Triple(9, Calls.INCOMING_TYPE, 22 * 60L) to 205L,
        Triple(0, Calls.OUTGOING_TYPE, 26 * 60L) to 780L,
        Triple(5, Calls.REJECTED_TYPE, 29 * 60L) to 0L,
        Triple(6, Calls.INCOMING_TYPE, 47 * 60L) to 420L,
        Triple(7, Calls.OUTGOING_TYPE, 50 * 60L) to 66L,
        Triple(8, Calls.INCOMING_TYPE, 70 * 60L) to 900L,
    )

    fun callLog(now: Long): List<Map<String, Any?>> = log.mapIndexed { i, (t, dur) ->
        val (pi, type, ago) = t
        val p = people.getOrNull(pi)
        val number = p?.number?.filter { it.isDigit() || it == '+' } ?: "+917208090123"
        mapOf(
            Calls._ID to (i + 1L), Calls.NUMBER to number, Calls.CACHED_NORMALIZED_NUMBER to (p?.normalized ?: number),
            Calls.TYPE to type, Calls.DATE to now - ago * MIN, Calls.DURATION to dur,
            Calls.NUMBER_PRESENTATION to Calls.PRESENTATION_ALLOWED, Calls.CACHED_NAME to p?.name,
            Calls.GEOCODED_LOCATION to "India", Calls.COUNTRY_ISO to "IN", Calls.NEW to 0, Calls.IS_READ to 1, Calls.FEATURES to 0,
        )
    }

    val note = "Wants the revised quote by email. Visit confirmed for Tuesday 11 AM; bring the signed agreement."
}

/** Serves [Demo] as the system Contacts provider. */
class DemoContactsProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private fun contactRow(p: Demo.Person) = mapOf(
        "_id" to p.id, "lookup" to p.lookup, "display_name" to p.name, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY to p.name,
        "starred" to if (p.starred) 1 else 0, "sort_key" to p.name, "contact_id" to p.id,
        "data1" to p.number, "data4" to p.normalized, "data2" to ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
        "number" to p.number, "normalized_number" to p.normalized, "type" to ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
        "is_super_primary" to 1, "account_name" to null, "account_type" to null,
    )

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val seg = uri.pathSegments
        val cols = projection ?: arrayOf("_id")
        val rows: List<Map<String, Any?>> = when {
            seg.firstOrNull()?.startsWith("phone_lookup") == true -> {
                val digits = uri.lastPathSegment.orEmpty().filter(Char::isDigit).takeLast(9)
                Demo.people.filter { digits.isNotEmpty() && it.number.filter(Char::isDigit).endsWith(digits) }.map(::contactRow)
            }
            seg.size >= 2 && seg[0] == "data" && seg[1] == "phones" -> Demo.people.map { contactRow(it) + ("_id" to it.id * 100) }
            seg.firstOrNull() == "data" -> {
                val id = args?.firstOrNull()?.toLongOrNull()
                Demo.people.filter { it.id == id }.flatMap { p ->
                    listOf(
                        contactRow(p) + mapOf("_id" to p.id * 100, "mimetype" to ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE, "raw_contact_id" to p.id),
                        mapOf("_id" to p.id * 100 + 1, "mimetype" to ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE, "raw_contact_id" to p.id,
                            "data1" to p.name.lowercase().replace(" ", ".").replace("dr..", "") + "@example.com", "data2" to 1),
                        mapOf("_id" to p.id * 100 + 2, "mimetype" to ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE, "raw_contact_id" to p.id,
                            "data1" to "Rao Interiors", "data4" to "Design lead"),
                    )
                }
            }
            seg.firstOrNull() == "raw_contacts" -> Demo.people.map { contactRow(it) }
            seg.firstOrNull() == "contacts" && seg.getOrNull(1) == "lookup" -> Demo.people.filter { it.lookup == seg.getOrNull(2) }.map(::contactRow)
            seg.firstOrNull() == "contacts" && seg.size >= 2 -> Demo.people.filter { it.id == seg[1].toLongOrNull() }.map(::contactRow)
            seg.firstOrNull() == "contacts" -> Demo.people.sortedBy { it.name }.map(::contactRow)
            else -> emptyList()
        }
        return MatrixCursor(cols).apply { rows.forEach { r -> addRow(cols.map { r[it] }) } }
    }
}

/** Serves [Demo.callLog] as the system call log. */
class DemoCallLogProvider : ContentProvider() {
    private val rows by lazy { Demo.callLog(System.currentTimeMillis()) }
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val cols = projection ?: arrayOf(Calls._ID)
        return MatrixCursor(cols).apply { rows.forEach { r -> addRow(cols.map { r[it] }) } }
    }
}

/** In-memory stand-in for the Android Keystore so encrypted notes work under Robolectric. */
class FakeAndroidKeyStore : Provider("AndroidKeyStore", 1.0, "test only") {
    init {
        put("KeyStore.AndroidKeyStore", Store::class.java.name)
        put("KeyGenerator.AES", Gen::class.java.name)
    }

    companion object { val keys: MutableMap<String, SecretKey> = Collections.synchronizedMap(HashMap()) }

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]
        override fun engineGetEntry(alias: String, protParam: java.security.KeyStore.ProtectionParameter?): java.security.KeyStore.Entry? =
            keys[alias]?.let { java.security.KeyStore.SecretKeyEntry(it) }
        override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String?): Certificate? = null
        override fun engineGetCreationDate(alias: String?) = Date()
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) { keys[alias] = key as SecretKey }
        override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit
        override fun engineDeleteEntry(alias: String) { keys.remove(alias) }
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys.toList())
        override fun engineContainsAlias(alias: String) = alias in keys
        override fun engineSize() = keys.size
        override fun engineIsKeyEntry(alias: String) = alias in keys
        override fun engineIsCertificateEntry(alias: String?) = false
        override fun engineGetCertificateAlias(cert: Certificate?): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    }

    class Gen : KeyGeneratorSpi() {
        private var alias = "default"
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
            (params as? KeyGenParameterSpec)?.let { alias = it.keystoreAlias }
        }
        override fun engineInit(keysize: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey {
            val g = KeyGenerator.getInstance("AES", "SunJCE"); g.init(256)
            return g.generateKey().also { keys[alias] = it }
        }
    }
}
