package facil.app

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import facil.voice.Person
import java.io.ByteArrayOutputStream

/** Someone in the phone's own contacts. [family] are Android's favourites: first in the list, and called for help. */
data class Contact(
    val person: Person,
    val number: String,
    val photo: Uri? = null,
    val family: Boolean = false,
    /** Set when an app on this phone can video-call them. */
    val video: Video? = null,
) {
    val id get() = person.id
    val name get() = person.name
}

data class Video(val data: Uri, val type: String, val app: String)

/**
 * Since Android 15 an app that was installed from a file is refused the phone and the messages, the latter without
 * a word, until "Allow restricted settings" is chosen in its settings. Apps cannot ask whether that was done, only
 * see that one of the two was granted.
 */
val Context.locked: Boolean get() = Build.VERSION.SDK_INT >= 35 && runCatching {
    packageManager.getInstallSourceInfo(packageName).packageSource in setOf(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE, PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
}.getOrDefault(false) && !Calls.isPhoneApp(this) && !may(Manifest.permission.READ_SMS)

fun Context.may(vararg permission: String) = permission.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Enough digits to tell people apart, however the number was written. */
fun tail(number: String) = number.filter { it.isDigit() }.takeLast(10).ifEmpty { number.lowercase() }

class Book(private val context: Context, private val store: Store) {
    private val cr get() = context.contentResolver

    fun load(): List<Contact> {
        if (!context.may(android.Manifest.permission.READ_CONTACTS)) return emptyList()
        val videos = videos()
        val found = LinkedHashMap<String, Contact>()
        cr.query(Phone.CONTENT_URI,
            arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_URI, Phone.STARRED, Phone.IS_SUPER_PRIMARY, Phone.TYPE),
            null, null, "${Phone.STARRED} DESC, ${Phone.DISPLAY_NAME} COLLATE LOCALIZED")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0).toString()
                val name = c.getString(1) ?: continue
                val number = c.getString(2) ?: continue
                // One number each: the one marked as main, or else the mobile.
                if (id in found && c.getInt(5) == 0 && c.getInt(6) != Phone.TYPE_MOBILE) continue
                val aliases = store.aliases(id).split(',').map { it.trim() }.filter { it.isNotEmpty() }
                found[id] = Contact(Person(id, name, aliases), number, c.getString(3)?.let(Uri::parse), c.getInt(4) == 1, videos[id])
            }
        }
        return found.values.toList()
    }

    /** The contact behind what was picked from the phone's own list. */
    fun picked(uri: Uri) = cr.query(uri, arrayOf(Phone.CONTACT_ID), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0).toString() else null }

    /** Apps such as WhatsApp add their own "video call" line to each contact. */
    private fun videos(): Map<String, Video> {
        val out = HashMap<String, Video>()
        val cols = arrayOf(ContactsContract.Data._ID, ContactsContract.Data.CONTACT_ID, ContactsContract.Data.MIMETYPE)
        for ((type, app) in videoTypes) {
            cr.query(ContactsContract.Data.CONTENT_URI, cols, "${ContactsContract.Data.MIMETYPE}=?", arrayOf(type), null)?.use { c ->
                while (c.moveToNext()) out.putIfAbsent(c.getLong(1).toString(),
                    Video(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, c.getLong(0)), type, app))
            }
        }
        return out
    }

    /** Adds or changes someone. Returns their contact id. */
    fun save(id: String?, name: String, number: String, aliases: String, family: Boolean, photo: Bitmap?): String? {
        val contact = id ?: add(name, number) ?: return null
        val raw = rawId(contact) ?: return null
        if (id != null) {
            set(raw, StructuredName.CONTENT_ITEM_TYPE, StructuredName.DISPLAY_NAME, name)
            set(raw, Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, number)
        }
        photo?.let {
            val jpeg = ByteArrayOutputStream().also { o -> it.compress(Bitmap.CompressFormat.JPEG, 88, o) }.toByteArray()
            set(raw, Photo.CONTENT_ITEM_TYPE, Photo.PHOTO, jpeg)
        }
        cr.update(uri(contact), ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (family) 1 else 0) }, null, null)
        store.setAliases(contact, aliases)
        return contact
    }

    fun delete(id: String) { cr.delete(uri(id), null, null) }

    private fun uri(id: String) = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id.toLong())

    private fun rawId(id: String) = cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
        "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(id), null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun add(name: String, number: String): String? {
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
            row().withValue(ContactsContract.Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, name).build(),
            row().withValue(ContactsContract.Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, number)
                .withValue(Phone.TYPE, Phone.TYPE_MOBILE).build(),
        )
        val raw = cr.applyBatch(ContactsContract.AUTHORITY, ops)[0].uri ?: return null
        return cr.query(raw, arrayOf(ContactsContract.RawContacts.CONTACT_ID), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0).toString() else null }
    }

    private fun row() = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)

    private fun set(raw: Long, type: String, column: String, value: Any) {
        val v = ContentValues().apply { if (value is ByteArray) put(column, value) else put(column, value.toString()) }
        val old = cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID, column),
            "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?", arrayOf("$raw", type), null)
            ?.use { if (it.moveToFirst()) it.getLong(0) to (value is String && it.getString(1) == value) else null }
        when {
            old == null -> cr.insert(ContactsContract.Data.CONTENT_URI, v.apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, raw); put(ContactsContract.Data.MIMETYPE, type)
            })
            // Untouched fields are left alone, so a first and last name are not run together for nothing.
            old.second -> Unit
            else -> cr.update(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, old.first), v, null, null)
        }
    }

    /** The newest call that went unanswered: number and moment. */
    fun missed(): Pair<String, Long>? {
        if (!context.may(android.Manifest.permission.READ_CALL_LOG)) return null
        return cr.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
            "${CallLog.Calls.TYPE}=? AND ${CallLog.Calls.DATE}>?",
            arrayOf("${CallLog.Calls.MISSED_TYPE}", "${maxOf(store.missedSeen, System.currentTimeMillis() - 3 * 86_400_000L)}"),
            "${CallLog.Calls.DATE} DESC")?.use { if (it.moveToFirst()) (it.getString(0) ?: "") to it.getLong(1) else null }
    }

    private companion object {
        val videoTypes = listOf(
            "vnd.android.cursor.item/vnd.com.whatsapp.video.call" to "com.whatsapp",
            "vnd.android.cursor.item/com.google.android.apps.tachyon.phone" to "com.google.android.apps.tachyon",
            "vnd.android.cursor.item/vnd.org.thoughtcrime.securesms.videocall" to "org.thoughtcrime.securesms",
        )
    }
}

/** A picture no bigger than it needs to be, or null if it cannot be read. */
fun Context.picture(uri: Uri, size: Int): Bitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    o.inSampleSize = Integer.highestOneBit(maxOf(1, minOf(o.outWidth, o.outHeight) / size))
    o.inJustDecodeBounds = false
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
}.getOrNull()
