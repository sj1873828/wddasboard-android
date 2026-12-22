package com.example.util

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.ContactsContract
import android.util.DisplayMetrics
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.example.data.model.AppShortcutItem
import com.example.data.model.ContactAppProfile
import com.example.data.model.DeviceContact
import com.example.data.model.InstalledApp
import com.example.data.model.InstalledMessengerApp
import com.example.data.model.MessagingPlatform
import com.example.data.model.canonicalPhoneKey
import com.example.data.model.normalizeForSearchText
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object AndroidSystemHelper {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val appBitmapCache = ConcurrentHashMap<String, Bitmap>()

    private val KNOWN_TELEGRAM_FORK_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.messenger.beta",
        "org.telegram.plus",
        "org.thunderdog.challegram",
        "tw.nekomimi.nekogram",
        "nekox.messenger",
        "uz.unnarsx.cherrygram",
        "com.radolyn.ayugram",
        "org.forkgram.messenger",
        "ir.ilmili.telegraph",
        "org.bgram.messenger",
        "app.nicegram",
        "org.vidogram.messenger",
        "it.owlgram.android",
        "com.exteragram.messenger"
    )

    private val KNOWN_WHATSAPP_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b"
    )

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getCachedAppBitmap(context: Context, packageName: String): Bitmap? {
        appBitmapCache[packageName]?.let { return it }
        return try {
            val bmp = context.packageManager.getApplicationIcon(packageName).toBitmap()
            appBitmapCache[packageName] = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun discoverMessagingApps(context: Context): List<InstalledMessengerApp> {
        val pm = context.packageManager
        val discovered = LinkedHashMap<String, InstalledMessengerApp>()

        fun addIfLaunchable(pkg: String, platform: MessagingPlatform, explicitLabel: String? = null) {
            if (pkg == context.packageName || discovered.containsKey(pkg)) return
            try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = explicitLabel?.takeIf { it.isNotBlank() }
                    ?: pm.getApplicationLabel(appInfo).toString().trim()
                if (label.isNotBlank()) {
                    discovered[pkg] = InstalledMessengerApp(pkg, label, platform)
                }
            } catch (_: Exception) {
            }
        }

        // 1. Discover ALL Telegram & Telegram fork apps via tg:// scheme
        val tgIntents = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=telegram")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/telegram"))
        )
        for (intent in tgIntents) {
            try {
                val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) +
                    pm.queryIntentActivities(intent, 0)
                for (ri in matches) {
                    val pkg = ri.activityInfo?.packageName ?: continue
                    // Skip browsers handling https://t.me unless package looks like telegram/fork
                    val lower = pkg.lowercase()
                    if (intent.data?.scheme == "https" &&
                        !lower.contains("telegram") &&
                        !lower.contains("gram") &&
                        !lower.contains("neko") &&
                        pkg !in KNOWN_TELEGRAM_FORK_PACKAGES
                    ) {
                        continue
                    }
                    val label = try {
                        ri.loadLabel(pm).toString().trim()
                    } catch (_: Exception) {
                        ""
                    }
                    addIfLaunchable(pkg, MessagingPlatform.TELEGRAM, label)
                }
            } catch (_: Exception) {
            }
        }

        // Check known Telegram fork package names directly as backup
        for (pkg in KNOWN_TELEGRAM_FORK_PACKAGES) {
            addIfLaunchable(pkg, MessagingPlatform.TELEGRAM)
        }

        // 2. Discover WhatsApp / WhatsApp Business via whatsapp:// scheme & known packages
        val waIntents = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=123456789")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=123456789"))
        )
        for (intent in waIntents) {
            try {
                val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) +
                    pm.queryIntentActivities(intent, 0)
                for (ri in matches) {
                    val pkg = ri.activityInfo?.packageName ?: continue
                    val lower = pkg.lowercase()
                    if (intent.data?.scheme == "https" && !lower.contains("whatsapp")) continue
                    val label = try {
                        ri.loadLabel(pm).toString().trim()
                    } catch (_: Exception) {
                        ""
                    }
                    addIfLaunchable(pkg, MessagingPlatform.WHATSAPP, label)
                }
            } catch (_: Exception) {
            }
        }
        for (pkg in KNOWN_WHATSAPP_PACKAGES) {
            addIfLaunchable(pkg, MessagingPlatform.WHATSAPP)
        }

        // 3. Discover Signal via sgnl://
        try {
            val sgnlIntent = Intent(Intent.ACTION_VIEW, Uri.parse("sgnl://signal.me/#p/+123456789"))
            for (ri in pm.queryIntentActivities(sgnlIntent, 0)) {
                val pkg = ri.activityInfo?.packageName ?: continue
                addIfLaunchable(pkg, MessagingPlatform.SIGNAL)
            }
        } catch (_: Exception) {
        }
        addIfLaunchable("org.thoughtcrime.securesms", MessagingPlatform.SIGNAL)

        return discovered.values.sortedWith(
            compareBy<InstalledMessengerApp> { it.platform.ordinal }
                .thenBy { it.label.lowercase() }
        )
    }

    fun queryShortcutCreatorApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_CREATE_SHORTCUT)
        val seen = LinkedHashMap<String, InstalledApp>()
        try {
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            for (ri in resolveInfos) {
                val act = ri.activityInfo ?: continue
                val pkg = act.packageName ?: continue
                if (pkg == context.packageName) continue
                val appLabel = try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString().trim()
                } catch (_: Exception) {
                    pkg
                }
                val shortcutActivityLabel = try {
                    ri.loadLabel(pm).toString().trim()
                } catch (_: Exception) {
                    appLabel
                }
                val display = if (shortcutActivityLabel.equals(appLabel, ignoreCase = true) || shortcutActivityLabel.isBlank()) {
                    appLabel
                } else {
                    "$appLabel · $shortcutActivityLabel"
                }
                val uniqueKey = "$pkg/${act.name}"
                seen[uniqueKey] = InstalledApp(
                    packageName = pkg,
                    activityName = act.name,
                    label = display
                )
            }
        } catch (_: Exception) {
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun queryDeviceContacts(context: Context): List<DeviceContact> {
        if (!hasContactsPermission(context)) return emptyList()

        val contactsMap = LinkedHashMap<String, DeviceContact>()
        val profilesByContactId = HashMap<String, MutableList<ContactAppProfile>>()
        val cr = context.contentResolver

        // 1. Query phone numbers first
        try {
            val phoneProjection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            )
            cr.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                phoneProjection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                    val lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx) ?: "" else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() ?: "" else ""
                    val phone = if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null
                    val photo = if (photoIdx >= 0) cursor.getString(photoIdx) else null

                    if (name.isNotBlank() && !contactsMap.containsKey(id)) {
                        contactsMap[id] = DeviceContact(
                            id = id,
                            lookupKey = lookupKey,
                            name = name,
                            phoneNumber = phone,
                            photoUri = photo
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 2. Query general Contacts table to include contacts without phone numbers
        try {
            val contactProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI
            )
            cr.query(
                ContactsContract.Contacts.CONTENT_URI,
                contactProjection,
                null,
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                    if (contactsMap.containsKey(id)) continue
                    val lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx) ?: "" else ""
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() ?: "" else ""
                    val photo = if (photoIdx >= 0) cursor.getString(photoIdx) else null

                    if (name.isNotBlank()) {
                        contactsMap[id] = DeviceContact(
                            id = id,
                            lookupKey = lookupKey,
                            name = name,
                            phoneNumber = null,
                            photoUri = photo
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 3. Query synced messaging Data rows (Telegram, Telegram X, forks, WhatsApp, Signal)
        try {
            val dataProjection = arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA3,
                ContactsContract.RawContacts.ACCOUNT_TYPE
            )
            val selection = "${ContactsContract.Data.MIMETYPE} LIKE ?"
            val selectionArgs = arrayOf("vnd.android.cursor.item/vnd.%")
            cr.query(
                ContactsContract.Data.CONTENT_URI,
                dataProjection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val rowIdIdx = cursor.getColumnIndex(ContactsContract.Data._ID)
                val contactIdIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val data1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                val acctIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)

                while (cursor.moveToNext()) {
                    val dataId = if (rowIdIdx >= 0) cursor.getLong(rowIdIdx) else continue
                    val contactId = if (contactIdIdx >= 0) cursor.getString(contactIdIdx) ?: continue else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: continue else continue
                    val data1 = if (data1Idx >= 0) cursor.getString(data1Idx) else null
                    val acct = if (acctIdx >= 0) cursor.getString(acctIdx) else null

                    val platform = classifyMimeToPlatform(mime, acct) ?: continue
                    val ownerPkg = extractPackageFromMimeOrAccount(mime, acct)
                    val list = profilesByContactId.getOrPut(contactId) { mutableListOf() }

                    // Prefer primary profile / message row per platform+owner
                    val isProfileOrMessage = mime.contains("profile", ignoreCase = true) ||
                        mime.contains("chat", ignoreCase = true) ||
                        mime.contains("message", ignoreCase = true) ||
                        !mime.contains("call", ignoreCase = true)

                    if (isProfileOrMessage && list.none { it.platform == platform && it.mimeType == mime }) {
                        list.add(
                            ContactAppProfile(
                                platform = platform,
                                mimeType = mime,
                                dataId = dataId,
                                handle = data1,
                                ownerPackage = ownerPkg
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        return contactsMap.values.map { c ->
            val profiles = profilesByContactId[c.id].orEmpty()
            if (profiles.isEmpty()) c else c.copy(appProfiles = profiles)
        }.sortedBy { it.name.lowercase() }
    }

    private fun classifyMimeToPlatform(mime: String, accountType: String?): MessagingPlatform? {
        val m = mime.lowercase()
        val a = accountType?.lowercase().orEmpty()
        return when {
            m.contains("whatsapp") || a.contains("whatsapp") -> MessagingPlatform.WHATSAPP
            m.contains("telegram") || m.contains("challegram") || m.contains("nekogram") ||
                m.contains("cherrygram") || m.contains("forkgram") || m.contains("ayugram") ||
                m.contains("telegraph") || a.contains("telegram") || a.contains("challegram") -> MessagingPlatform.TELEGRAM
            m.contains("signal") || m.contains("securesms") || a.contains("signal") -> MessagingPlatform.SIGNAL
            else -> null
        }
    }

    private fun extractPackageFromMimeOrAccount(mime: String, accountType: String?): String? {
        val acct = accountType?.trim()
        if (!acct.isNullOrBlank() && acct.contains('.')) {
            return acct
        }
        val clean = mime.removePrefix("vnd.android.cursor.item/vnd.")
        return when {
            clean.startsWith("com.whatsapp.w4b") -> "com.whatsapp.w4b"
            clean.startsWith("com.whatsapp") -> "com.whatsapp"
            clean.startsWith("org.telegram.messenger") -> "org.telegram.messenger"
            clean.startsWith("org.thunderdog.challegram") -> "org.thunderdog.challegram"
            else -> null
        }
    }

    fun queryAppShortcuts(context: Context): List<AppShortcutItem> {
        val resultMap = LinkedHashMap<String, AppShortcutItem>()
        val pm = context.packageManager

        // 1. System LauncherApps shortcuts (API 25+, available if app has shortcut host permission)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            try {
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                if (launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                    var flags = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        flags = flags or LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
                    }
                    val query = LauncherApps.ShortcutQuery().apply {
                        setQueryFlags(flags)
                    }
                    val systemShortcuts = launcherApps.getShortcuts(query, Process.myUserHandle())
                    systemShortcuts?.forEach { info ->
                        if (info.isEnabled) {
                            val appLabel = try {
                                val appInfo = pm.getApplicationInfo(info.`package`, 0)
                                pm.getApplicationLabel(appInfo).toString()
                            } catch (_: Exception) {
                                info.`package`
                            }
                            val shortLbl = info.shortLabel?.toString()?.trim().orEmpty()
                            val longLbl = info.longLabel?.toString()?.trim().orEmpty()
                            val label = shortLbl.ifBlank { longLbl }.ifBlank { info.id }
                            val key = "${info.`package`}:${info.id}"
                            resultMap[key] = AppShortcutItem(
                                id = info.id,
                                packageName = info.`package`,
                                appName = appLabel,
                                label = label,
                                longLabel = longLbl,
                                isSystemShortcutInfo = true
                            )
                        }
                    }
                }
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }

        // 2. Parse static manifest XML shortcuts (android.app.shortcuts) for launchable apps
        try {
            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.GET_META_DATA)
            for (ri in resolveInfos) {
                val actInfo = ri.activityInfo ?: continue
                val pkg = actInfo.packageName ?: continue
                if (pkg == context.packageName) continue

                val shortcutXmlResId = actInfo.metaData?.getInt("android.app.shortcuts", 0) ?: 0
                if (shortcutXmlResId == 0) continue

                val appLabel = try {
                    ri.loadLabel(pm).toString()
                } catch (_: Exception) {
                    pkg
                }

                try {
                    val parser = pm.getXml(pkg, shortcutXmlResId, actInfo.applicationInfo) ?: continue
                    val parsed = parseShortcutsXml(context, pm, parser, pkg, appLabel)
                    parser.close()
                    for (sc in parsed) {
                        val key = "${sc.packageName}:${sc.id}"
                        if (!resultMap.containsKey(key)) {
                            resultMap[key] = sc
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }

        return resultMap.values.sortedBy { it.label.lowercase() }
    }

    /**
     * Generates deterministic, cross-device contact chat shortcuts for WhatsApp, Telegram,
     * and installed Telegram forks (e.g., Telegram X, Nekogram, Plus Messenger, Cherrygram, etc.).
     */
    fun buildMessagingContactShortcuts(
        contacts: List<DeviceContact>,
        messengerApps: List<InstalledMessengerApp>
    ): List<AppShortcutItem> {
        if (contacts.isEmpty() || messengerApps.isEmpty()) return emptyList()

        val result = ArrayList<AppShortcutItem>()
        val tgApps = messengerApps.filter { it.platform == MessagingPlatform.TELEGRAM }
        val waApps = messengerApps.filter { it.platform == MessagingPlatform.WHATSAPP }
        val signalApps = messengerApps.filter { it.platform == MessagingPlatform.SIGNAL }

        for (contact in contacts) {
            val phoneKey = canonicalPhoneKey(contact.phoneNumber)
            val normName = normalizeForSearchText(contact.name)
            val stableTarget = phoneKey.ifBlank { normName }.ifBlank { continue }
            val hasPhone = !contact.phoneNumber.isNullOrBlank() && phoneKey.isNotEmpty()

            // Telegram & ALL Telegram forks
            val tgProfile = contact.appProfiles.firstOrNull { it.platform == MessagingPlatform.TELEGRAM }
            if (tgProfile != null || hasPhone) {
                for (tgApp in tgApps) {
                    val matchingDataProfile = contact.appProfiles.firstOrNull {
                        it.platform == MessagingPlatform.TELEGRAM &&
                            (it.ownerPackage == null || it.ownerPackage == tgApp.packageName)
                    } ?: tgProfile

                    result.add(
                        AppShortcutItem(
                            id = "chat_tg_${tgApp.packageName}_$stableTarget",
                            packageName = tgApp.packageName,
                            appName = tgApp.label,
                            label = "${contact.name} (${tgApp.label})",
                            longLabel = "Chat en ${tgApp.label} con ${contact.name}",
                            targetPackage = tgApp.packageName,
                            contactId = contact.id,
                            phoneNumber = contact.phoneNumber,
                            contactPhotoUri = contact.photoUri,
                            dataId = matchingDataProfile?.dataId ?: 0L,
                            dataMimeType = matchingDataProfile?.mimeType,
                            messagingPlatform = MessagingPlatform.TELEGRAM
                        )
                    )
                }
            }

            // WhatsApp & WhatsApp Business
            val waProfile = contact.appProfiles.firstOrNull { it.platform == MessagingPlatform.WHATSAPP }
            if (waProfile != null || hasPhone) {
                for (waApp in waApps) {
                    val matchingDataProfile = contact.appProfiles.firstOrNull {
                        it.platform == MessagingPlatform.WHATSAPP &&
                            (it.ownerPackage == null || it.ownerPackage == waApp.packageName)
                    } ?: waProfile

                    result.add(
                        AppShortcutItem(
                            id = "chat_wa_${waApp.packageName}_$stableTarget",
                            packageName = waApp.packageName,
                            appName = waApp.label,
                            label = "${contact.name} (${waApp.label})",
                            longLabel = "Chat en ${waApp.label} con ${contact.name}",
                            targetPackage = waApp.packageName,
                            contactId = contact.id,
                            phoneNumber = contact.phoneNumber,
                            contactPhotoUri = contact.photoUri,
                            dataId = matchingDataProfile?.dataId ?: 0L,
                            dataMimeType = matchingDataProfile?.mimeType,
                            messagingPlatform = MessagingPlatform.WHATSAPP
                        )
                    )
                }
            }

            // Signal
            val signalProfile = contact.appProfiles.firstOrNull { it.platform == MessagingPlatform.SIGNAL }
            if (signalProfile != null || hasPhone) {
                for (sigApp in signalApps) {
                    result.add(
                        AppShortcutItem(
                            id = "chat_sig_${sigApp.packageName}_$stableTarget",
                            packageName = sigApp.packageName,
                            appName = sigApp.label,
                            label = "${contact.name} (${sigApp.label})",
                            longLabel = "Chat en ${sigApp.label} con ${contact.name}",
                            targetPackage = sigApp.packageName,
                            contactId = contact.id,
                            phoneNumber = contact.phoneNumber,
                            contactPhotoUri = contact.photoUri,
                            dataId = signalProfile?.dataId ?: 0L,
                            dataMimeType = signalProfile?.mimeType,
                            messagingPlatform = MessagingPlatform.SIGNAL
                        )
                    )
                }
            }
        }
        return result
    }

    private fun parseShortcutsXml(
        context: Context,
        pm: PackageManager,
        parser: XmlResourceParser,
        packageName: String,
        appName: String
    ): List<AppShortcutItem> {
        val list = mutableListOf<AppShortcutItem>()
        val appRes = try {
            pm.getResourcesForApplication(packageName)
        } catch (_: Exception) {
            null
        }

        var currentId = ""
        var currentEnabled = true
        var currentShortLabel = ""
        var currentLongLabel = ""
        var currentIconRes = 0
        var intentAction: String? = null
        var intentData: String? = null
        var targetPkg: String? = null
        var targetCls: String? = null
        var insideShortcut = false

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "shortcut" -> {
                            insideShortcut = true
                            currentId = parser.getAttributeValue(ANDROID_NS, "shortcutId") ?: ""
                            currentEnabled = parser.getAttributeBooleanValue(ANDROID_NS, "enabled", true)
                            currentShortLabel = resolveXmlString(parser, appRes, "shortcutShortLabel")
                            currentLongLabel = resolveXmlString(parser, appRes, "shortcutLongLabel")
                            currentIconRes = parser.getAttributeResourceValue(ANDROID_NS, "icon", 0)
                            intentAction = null
                            intentData = null
                            targetPkg = null
                            targetCls = null
                        }
                        "intent" -> {
                            if (insideShortcut && intentAction == null && targetCls == null) {
                                intentAction = parser.getAttributeValue(ANDROID_NS, "action")
                                intentData = parser.getAttributeValue(ANDROID_NS, "data")
                                targetPkg = parser.getAttributeValue(ANDROID_NS, "targetPackage")
                                targetCls = parser.getAttributeValue(ANDROID_NS, "targetClass")
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "shortcut" && insideShortcut) {
                        insideShortcut = false
                        val label = currentShortLabel.ifBlank { currentLongLabel }
                        if (currentEnabled && currentId.isNotBlank() && label.isNotBlank()) {
                            val testIntent = buildIntentFromShortcut(
                                packageName = packageName,
                                action = intentAction,
                                data = intentData,
                                targetPackage = targetPkg,
                                targetClass = targetCls
                            )
                            if (testIntent != null && isShortcutIntentLaunchable(context, pm, testIntent)) {
                                list.add(
                                    AppShortcutItem(
                                        id = currentId,
                                        packageName = packageName,
                                        appName = appName,
                                        label = label,
                                        longLabel = currentLongLabel,
                                        iconResId = currentIconRes,
                                        intentAction = intentAction,
                                        intentData = intentData,
                                        targetPackage = targetPkg ?: packageName,
                                        targetClass = targetCls,
                                        isSystemShortcutInfo = false
                                    )
                                )
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return list
    }

    private fun resolveXmlString(
        parser: XmlResourceParser,
        appRes: android.content.res.Resources?,
        attrName: String
    ): String {
        val resId = parser.getAttributeResourceValue(ANDROID_NS, attrName, 0)
        if (resId != 0 && appRes != null) {
            try {
                return appRes.getString(resId).trim()
            } catch (_: Exception) {
            }
        }
        return parser.getAttributeValue(ANDROID_NS, attrName)?.trim().orEmpty()
    }

    private fun buildIntentFromShortcut(
        packageName: String,
        action: String?,
        data: String?,
        targetPackage: String?,
        targetClass: String?
    ): Intent? {
        if (action.isNullOrBlank() && targetClass.isNullOrBlank() && data.isNullOrBlank()) return null
        return Intent(action ?: Intent.ACTION_VIEW).apply {
            if (!data.isNullOrBlank()) {
                this.data = Uri.parse(data)
            }
            val pkg = targetPackage?.takeIf { it.isNotBlank() } ?: packageName
            if (!targetClass.isNullOrBlank()) {
                val cls = if (targetClass.startsWith(".")) "$pkg$targetClass" else targetClass
                setClassName(pkg, cls)
            } else {
                setPackage(pkg)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun isShortcutIntentLaunchable(context: Context, pm: PackageManager, intent: Intent): Boolean {
        return try {
            val resolved = pm.resolveActivity(intent, 0) ?: return false
            val actInfo = resolved.activityInfo ?: return false
            actInfo.exported || actInfo.packageName == context.packageName
        } catch (_: Exception) {
            false
        }
    }

    fun openContactInMessenger(
        context: Context,
        contact: DeviceContact,
        messengerApp: InstalledMessengerApp
    ): Boolean {
        val matchingProfile = contact.appProfiles.firstOrNull {
            it.platform == messengerApp.platform &&
                (it.ownerPackage == null || it.ownerPackage == messengerApp.packageName)
        } ?: contact.appProfiles.firstOrNull { it.platform == messengerApp.platform }

        return launchMessengerChat(
            context = context,
            platform = messengerApp.platform,
            targetPackage = messengerApp.packageName,
            phoneNumber = contact.phoneNumber,
            dataId = matchingProfile?.dataId ?: 0L,
            dataMimeType = matchingProfile?.mimeType,
            profileHandle = matchingProfile?.handle
        )
    }

    fun launchMessengerChat(
        context: Context,
        platform: MessagingPlatform,
        targetPackage: String,
        phoneNumber: String?,
        dataId: Long = 0L,
        dataMimeType: String? = null,
        profileHandle: String? = null
    ): Boolean {
        // 1. If we have a ContactsContract.Data row, try launching directly via MIME+Data URI for matching app
        if (dataId > 0L && !dataMimeType.isNullOrBlank()) {
            try {
                val dataUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
                val targetedIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataUri, dataMimeType)
                    setPackage(targetPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (context.packageManager.resolveActivity(targetedIntent, 0) != null) {
                    context.startActivity(targetedIntent)
                    return true
                }
            } catch (_: Exception) {
            }
        }

        // 2. Phone / handle-based deep link targeted directly at the chosen app or Telegram fork
        val digitsOnly = phoneNumber?.filter { it.isDigit() }.orEmpty()
        val phoneWithPlus = phoneNumber?.trim()?.let { raw ->
            if (raw.startsWith("+")) "+$digitsOnly" else digitsOnly
        }.orEmpty()

        val candidateUris = when (platform) {
            MessagingPlatform.TELEGRAM -> buildList {
                val cleanHandle = profileHandle?.trim()?.removePrefix("@")?.takeIf {
                    it.isNotBlank() && !it.contains(" ") && it.any { ch -> ch.isLetter() }
                }
                if (cleanHandle != null) {
                    add(Uri.parse("tg://resolve?domain=${Uri.encode(cleanHandle)}"))
                }
                if (digitsOnly.isNotEmpty()) {
                    add(Uri.parse("tg://resolve?phone=$digitsOnly"))
                    add(Uri.parse("https://t.me/+$digitsOnly"))
                }
            }
            MessagingPlatform.WHATSAPP -> buildList {
                if (digitsOnly.isNotEmpty()) {
                    add(Uri.parse("whatsapp://send?phone=$digitsOnly"))
                    add(Uri.parse("https://api.whatsapp.com/send?phone=$digitsOnly"))
                }
            }
            MessagingPlatform.SIGNAL -> buildList {
                if (phoneWithPlus.isNotEmpty()) {
                    val plusNum = if (phoneWithPlus.startsWith("+")) phoneWithPlus else "+$phoneWithPlus"
                    add(Uri.parse("sgnl://signal.me/#p/${Uri.encode(plusNum)}"))
                }
            }
            MessagingPlatform.OTHER -> emptyList()
        }

        for (uri in candidateUris) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(targetPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }

        // 3. If targeted package failed on Data URI but Data URI exists without forced package, let Android resolve it
        if (dataId > 0L && !dataMimeType.isNullOrBlank()) {
            try {
                val dataUri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
                val openIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(dataUri, dataMimeType)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(openIntent)
                return true
            } catch (_: Exception) {
            }
        }

        // 4. Final fallback: launch the chosen messenger / fork directly
        return try {
            val fallback = context.packageManager.getLaunchIntentForPackage(targetPackage)
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun launchShortcut(context: Context, shortcut: AppShortcutItem): Boolean {
        // 1. Imported ACTION_CREATE_SHORTCUT intent
        if (shortcut.isImportedShortcut && !shortcut.intentUri.isNullOrBlank()) {
            try {
                val parsed = Intent.parseUri(shortcut.intentUri, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(parsed)
                return true
            } catch (_: Exception) {
            }
        }

        // 2. Contact chat shortcut (Telegram, Telegram forks, WhatsApp, Signal)
        if (shortcut.messagingPlatform != null) {
            return launchMessengerChat(
                context = context,
                platform = shortcut.messagingPlatform,
                targetPackage = shortcut.targetPackage ?: shortcut.packageName,
                phoneNumber = shortcut.phoneNumber,
                dataId = shortcut.dataId,
                dataMimeType = shortcut.dataMimeType
            )
        }

        // 3. System LauncherApps shortcut
        if (shortcut.isSystemShortcutInfo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            try {
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                if (launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                    launcherApps.startShortcut(
                        shortcut.packageName,
                        shortcut.id,
                        null,
                        null,
                        Process.myUserHandle()
                    )
                    return true
                }
            } catch (_: Exception) {
            }
        }

        // 4. Static XML shortcut intent
        val intent = buildIntentFromShortcut(
            packageName = shortcut.packageName,
            action = shortcut.intentAction,
            data = shortcut.intentData,
            targetPackage = shortcut.targetPackage,
            targetClass = shortcut.targetClass
        )
        if (intent != null) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }

        // 5. Graceful fallback to parent app launcher intent
        return try {
            val fallback = context.packageManager.getLaunchIntentForPackage(shortcut.packageName)
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun loadShortcutBitmap(context: Context, shortcut: AppShortcutItem): Bitmap? {
        if (!shortcut.customIconPath.isNullOrBlank()) {
            try {
                val file = File(shortcut.customIconPath)
                if (file.exists()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { return it }
                }
            } catch (_: Exception) {
            }
        }

        val pm = context.packageManager
        if (shortcut.isSystemShortcutInfo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            try {
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                if (launcherApps != null && launcherApps.hasShortcutHostPermission()) {
                    var flags = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        flags = flags or LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
                    }
                    val query = LauncherApps.ShortcutQuery().apply {
                        setPackage(shortcut.packageName)
                        setShortcutIds(listOf(shortcut.id))
                        setQueryFlags(flags)
                    }
                    val info = launcherApps.getShortcuts(query, Process.myUserHandle())?.firstOrNull()
                    if (info != null) {
                        val drawable = launcherApps.getShortcutIconDrawable(info, DisplayMetrics.DENSITY_DEFAULT)
                        if (drawable != null) return drawable.toBitmap()
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (shortcut.iconResId != 0) {
            try {
                val res = pm.getResourcesForApplication(shortcut.packageName)
                val drawable = res.getDrawable(shortcut.iconResId, null)
                if (drawable != null) return drawable.toBitmap()
            } catch (_: Exception) {
            }
        }

        return getCachedAppBitmap(context, shortcut.packageName)
    }
}
