package com.voicemobile.controller.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class ContactResolver(context: Context) {

    private val appContext = context.applicationContext

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun findContact(query: String): ContactEntry? = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext null
        val contacts = loadPhoneContacts()
        ContactMatcher.findBestMatch(query, contacts)
    }

    suspend fun findContacts(query: String): List<ContactEntry> = withContext(Dispatchers.IO) {
        if (!hasContactsPermission()) return@withContext emptyList()
        val contacts = loadPhoneContacts()
        ContactMatcher.findAllMatches(query, contacts)
    }

    fun detectDefaultCountryDialCode(): String {
        val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val iso = (tm?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: tm?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country)
            .lowercase(Locale.ROOT)
        return COUNTRY_ISO_TO_DIAL[iso] ?: "91"
    }

    private fun loadPhoneContacts(): List<ContactEntry> {
        val nicknamesByContactId = loadContactNicknames()
        val list = mutableListOf<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"

        try {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val contactId = if (idIndex >= 0) cursor.getLong(idIndex) else -1L
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex)?.trim().orEmpty() else ""
                    val number = if (numberIndex >= 0) cursor.getString(numberIndex)?.trim().orEmpty() else ""
                    val nick = nicknamesByContactId[contactId]
                    if (name.isNotEmpty() && number.isNotEmpty()) {
                        list.add(ContactEntry(displayName = name, phoneNumber = number, nickname = nick))
                    }
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        }
        return list.distinctBy { "${it.displayName.lowercase()}|${normalizeDigits(it.phoneNumber)}" }
    }

    private fun loadContactNicknames(): Map<Long, String> {
        val map = mutableMapOf<Long, String>()
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.CommonDataKinds.Nickname.NAME
        )
        val selection = "${ContactsContract.Data.MIMETYPE} = ?"
        val selectionArgs = arrayOf(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE)
        try {
            appContext.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val nickIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Nickname.NAME)
                while (cursor.moveToNext()) {
                    val cid = if (idIndex >= 0) cursor.getLong(idIndex) else -1L
                    val nick = if (nickIndex >= 0) cursor.getString(nickIndex)?.trim().orEmpty() else ""
                    if (cid >= 0 && nick.isNotEmpty()) {
                        map.putIfAbsent(cid, nick)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    companion object {
        private val COUNTRY_ISO_TO_DIAL = mapOf(
            "in" to "91",
            "us" to "1",
            "ca" to "1",
            "gb" to "44",
            "uk" to "44",
            "au" to "61",
            "ae" to "971",
            "sg" to "65",
            "de" to "49",
            "fr" to "33",
            "np" to "977",
            "bd" to "880",
            "pk" to "92"
        )

        fun normalizeDigits(phone: String): String {
            return phone.replace(Regex("""[^\d+]"""), "")
        }

        fun toWhatsAppDigits(phone: String, defaultCountryDialCode: String = "91"): String {
            val trimmed = phone.trim()
            val digitsOnly = trimmed.replace(Regex("""[^\d]"""), "")
            return when {
                trimmed.startsWith("+") -> digitsOnly
                digitsOnly.startsWith("0") && digitsOnly.length == 11 -> "$defaultCountryDialCode${digitsOnly.drop(1)}"
                digitsOnly.length == 10 -> "$defaultCountryDialCode$digitsOnly"
                else -> digitsOnly
            }
        }
    }
}
