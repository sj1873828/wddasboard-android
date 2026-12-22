package com.example

import com.example.data.model.Dashboard1Item
import com.example.data.model.Dashboard2Item
import com.example.data.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTestSuite {

  @Test
  fun `search engine url generation with query param`() {
    val engine = SearchEngine(
      prefix = "g",
      name = "Google",
      baseUrl = "https://www.google.com/search",
      queryParam = "q",
      byPath = false
    )
    val url = engine.buildSearchUrl("android compose")
    assertEquals("https://www.google.com/search?q=android+compose", url)
  }

  @Test
  fun `search engine url generation by path`() {
    val engine = SearchEngine(
      prefix = "w",
      name = "Wikipedia",
      baseUrl = "https://es.wikipedia.org/wiki/",
      queryParam = "",
      byPath = true
    )
    val url = engine.buildSearchUrl("Linux")
    assertEquals("https://es.wikipedia.org/wiki/Linux", url)
  }

  @Test
  fun `dashboard 1 item folder detection`() {
    val folderItem = Dashboard1Item(
      url = "CATEGORY:social",
      img = "",
      name = "Social"
    )
    assertTrue(folderItem.isFolder)
    assertEquals("social", folderItem.folderTag)
  }

  @Test
  fun `dashboard 2 sorting order pinned first then clicks count`() {
    val items = listOf(
      Dashboard2Item(url = "1", img = "", text = "Low Unpinned", count = 2, pinned = false),
      Dashboard2Item(url = "2", img = "", text = "High Unpinned", count = 50, pinned = false),
      Dashboard2Item(url = "3", img = "", text = "Pinned Low", count = 1, pinned = true)
    )

    val sorted = items.sortedWith(
      compareByDescending<Dashboard2Item> { it.pinned }
        .thenByDescending { it.count }
    )

    assertEquals("Pinned Low", sorted[0].text)
    assertEquals("High Unpinned", sorted[1].text)
    assertEquals("Low Unpinned", sorted[2].text)
  }

  @Test
  fun `resolveWebDavUrl prepends server root for relative paths`() {
    val server = "http://192.168.1.116:8080/dav/"
    val relativePath = "icon/nextcloud.png"
    val resolved = com.example.data.model.resolveWebDavUrl(relativePath, server)
    assertEquals("http://192.168.1.116:8080/dav/icon/nextcloud.png", resolved)

    val rootRelative = "/dav/apps/note.html"
    val resolvedRoot = com.example.data.model.resolveWebDavUrl(rootRelative, server)
    assertEquals("http://192.168.1.116:8080/dav/apps/note.html", resolvedRoot)

    val absoluteUrl = "https://www.google.com/icon.png"
    val resolvedAbs = com.example.data.model.resolveWebDavUrl(absoluteUrl, server)
    assertEquals(absoluteUrl, resolvedAbs)
  }

  @Test
  fun `webdav config alwaysSync defaults to true`() {
    val config = com.example.data.model.WebDavConfig(
      serverUrl = "http://192.168.1.116",
      username = "user",
      password = "pwd"
    )
    assertTrue(config.alwaysSync)
    assertTrue(config.isConfigured)
  }

  @Test
  fun `dashboard grid config defaults to 5 columns and 64dp icon size`() {
    val gridConfig = com.example.data.model.DashboardGridConfig()
    assertEquals(5, gridConfig.columnsPerRow)
    assertEquals(64, gridConfig.iconSizeDp)
  }

  @Test
  fun `dashboard 1 item with mapped package identifies as local android app`() {
    val item = Dashboard1Item(
      url = "https://mail.google.com",
      img = "gmail.png",
      name = "Gmail",
      mappedPackage = "com.google.android.gm",
      mappedActivity = "com.google.android.gm.ConversationListActivityGmail",
      mappedAppName = "Gmail"
    )
    assertTrue(!item.mappedPackage.isNullOrEmpty())
    assertEquals("com.google.android.gm", item.mappedPackage)
    assertEquals("Gmail", item.mappedAppName)
  }

  @Test
  fun `dashboard 2 item mapped from installed app has correct attributes`() {
    val installedApp = com.example.data.model.InstalledApp(
      packageName = "org.telegram.messenger",
      activityName = "org.telegram.ui.LaunchActivity",
      label = "Telegram"
    )
    val item = Dashboard2Item(
      id = "installed_app_${installedApp.packageName}",
      url = "android://${installedApp.packageName}",
      img = "",
      text = installedApp.label,
      count = 0,
      category = "apps",
      pinned = false,
      mappedPackage = installedApp.packageName,
      mappedActivity = installedApp.activityName,
      mappedAppName = installedApp.label
    )
    assertEquals("apps", item.category)
    assertEquals("Telegram", item.text)
    assertEquals("android://org.telegram.messenger", item.url)
    assertEquals("org.telegram.messenger", item.mappedPackage)
  }

  @Test
  fun `chat html parser parses data-date, text, link preview and youtube badge while ignoring date separators`() {
    val sampleHtml = """
      <div class="msg-date-separator">22/11/2026</div>
      <div class="msg-bubble" data-date="2026-11-22">
        <div class="msg-text">
          Mira este video https://youtube.com/watch?v=dQw4w9WgXcQ
          <div class="msg-link-preview">
            <div style="font-size:0.85rem; font-weight:600; margin-bottom:4px; color:#e0e0e0;">Vídeo de prueba</div>
            <a href="https://youtube.com/watch?v=dQw4w9WgXcQ" target="_blank">
              <div class="yt-thumb-wrapper">
                <img src="https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" class="chat-img-preview">
                <span class="yt-play-badge"></span>
              </div>
            </a>
          </div>
          <a href="./chat_attachments/foto.jpg" target="_blank"><img src="./chat_attachments/foto.jpg" class="chat-img-preview"></a>
        </div>
        <span class="msg-time">22/11/2026 14:30</span>
      </div>
    """.trimIndent()

    val parsed = com.example.util.ChatHtmlHelper.parseMessagesHtml(sampleHtml)
    assertEquals(1, parsed.size)
    val msg = parsed[0]
    assertEquals("2026-11-22", msg.dataDate)
    assertEquals("22/11/2026 14:30", msg.timeText)
    assertEquals("Mira este video https://youtube.com/watch?v=dQw4w9WgXcQ", msg.text)
    assertEquals(1, msg.linkPreviews.size)
    assertTrue(msg.linkPreviews[0].isYoutube)
    assertEquals("Vídeo de prueba", msg.linkPreviews[0].title)
    assertEquals(1, msg.attachments.size)
    assertEquals("./chat_attachments/foto.jpg", msg.attachments[0].href)
    assertTrue(msg.attachments[0].isImage)

    val serialized = com.example.util.ChatHtmlHelper.serializeAllMessagesHtml(parsed)
    assertTrue(!serialized.contains("msg-date-separator"))
    assertTrue(serialized.contains("""data-date="2026-11-22""""))
    assertTrue(serialized.contains("yt-thumb-wrapper"))
    assertTrue(serialized.contains("yt-play-badge"))
  }

  @Test
  fun `resolveMessageRelativeUrl resolves chat attachments relative to messages html path`() {
    val resolved = com.example.data.model.resolveMessageRelativeUrl(
      rawHref = "./chat_attachments/123_photo.jpg",
      messagesPath = "/dav/Notas/html/notas/messages.html",
      serverUrl = "http://192.168.1.116:8080/dav/"
    )
    assertEquals("http://192.168.1.116:8080/dav/Notas/html/notas/chat_attachments/123_photo.jpg", resolved)
  }

  @Test
  fun `android search results prioritize highest usageCount across apps contacts and shortcuts`() {
    val app = com.example.data.model.AndroidSearchResult.AppItem(
      app = com.example.data.model.InstalledApp("com.whatsapp", "Main", "WhatsApp"),
      usageCount = 3,
      lastUsedMs = 100L
    )
    val contact = com.example.data.model.AndroidSearchResult.ContactItem(
      contact = com.example.data.model.DeviceContact("42", "k42", "Ana Garcia", "+34600111222"),
      usageCount = 12,
      lastUsedMs = 200L
    )
    val shortcut = com.example.data.model.AndroidSearchResult.ShortcutItem(
      shortcut = com.example.data.model.AppShortcutItem(
        id = "new_note",
        packageName = "com.notes",
        appName = "Notes",
        label = "Nueva Nota"
      ),
      usageCount = 7,
      lastUsedMs = 150L
    )

    val sorted = listOf(app, contact, shortcut).sortedWith(
      compareByDescending<com.example.data.model.AndroidSearchResult> { it.usageCount }
        .thenByDescending { it.lastUsedMs }
        .thenBy { it.sortLabel }
    )

    assertEquals("contact:phone:600111222", sorted[0].usageKey)
    assertEquals("shortcut:com.notes:new_note", sorted[1].usageKey)
    assertEquals("app:com.whatsapp", sorted[2].usageKey)
  }

  @Test
  fun `url detection in shared text separates URL shares from plain notes`() {
    val urlShare = "Artículo interesante\nhttps://developer.android.com/jetpack/compose"
    val urls = com.example.util.ChatHtmlHelper.extractUrls(urlShare)
    assertEquals(1, urls.size)
    assertEquals("https://developer.android.com/jetpack/compose", urls[0])

    val noteShare = "Recordar comprar café y pan"
    assertTrue(com.example.util.ChatHtmlHelper.extractUrls(noteShare).isEmpty())
  }

  @Test
  fun `stableContactUsageKey normalizes phone formats across devices`() {
    val devAContact = com.example.data.model.DeviceContact(
      id = "42",
      lookupKey = "k42",
      name = "Juan Pérez",
      phoneNumber = "+34 600 111 222"
    )
    val devBContact = com.example.data.model.DeviceContact(
      id = "998",
      lookupKey = "k998",
      name = "Juan Perez",
      phoneNumber = "600-111-222"
    )
    assertEquals(
      com.example.data.model.stableContactUsageKey(devAContact),
      com.example.data.model.stableContactUsageKey(devBContact)
    )
    assertEquals("contact:phone:600111222", com.example.data.model.stableContactUsageKey(devAContact))
  }

  @Test
  fun `mergeUsageMaps combines highest usage counts from multiple devices`() {
    val local = mapOf(
      "app:com.whatsapp" to (3 to 1000L),
      "contact:phone:600111222" to (5 to 2000L)
    )
    val remote = mapOf(
      "app:com.whatsapp" to (9 to 3000L),
      "shortcut:org.telegram.messenger:chat_tg_org.telegram.messenger_600111222" to (4 to 2500L)
    )
    val merged = com.example.data.repository.DashboardRepository.mergeUsageMaps(local, remote)
    assertEquals(9 to 3000L, merged["app:com.whatsapp"])
    assertEquals(5 to 2000L, merged["contact:phone:600111222"])
    assertEquals(
      4 to 2500L,
      merged["shortcut:org.telegram.messenger:chat_tg_org.telegram.messenger_600111222"]
    )
  }

  @Test
  fun `buildMessagingContactShortcuts generates deterministic shortcuts for Telegram forks and WhatsApp`() {
    val contacts = listOf(
      com.example.data.model.DeviceContact(
        id = "12",
        lookupKey = "l12",
        name = "Ana",
        phoneNumber = "+34 611 222 333"
      )
    )
    val messengers = listOf(
      com.example.data.model.InstalledMessengerApp(
        packageName = "org.telegram.messenger",
        label = "Telegram",
        platform = com.example.data.model.MessagingPlatform.TELEGRAM
      ),
      com.example.data.model.InstalledMessengerApp(
        packageName = "tw.nekomimi.nekogram",
        label = "Nekogram",
        platform = com.example.data.model.MessagingPlatform.TELEGRAM
      ),
      com.example.data.model.InstalledMessengerApp(
        packageName = "com.whatsapp",
        label = "WhatsApp",
        platform = com.example.data.model.MessagingPlatform.WHATSAPP
      )
    )

    val shortcuts = com.example.util.AndroidSystemHelper.buildMessagingContactShortcuts(contacts, messengers)
    assertEquals(3, shortcuts.size)
    assertTrue(shortcuts.any { it.packageName == "tw.nekomimi.nekogram" && it.label == "Ana (Nekogram)" })
    assertTrue(shortcuts.any { it.packageName == "com.whatsapp" && it.label == "Ana (WhatsApp)" })
    assertTrue(shortcuts.all { it.id.endsWith("_611222333") })
  }

  @Test
  fun `android list config defaults are doubled and bounds are sanitized`() {
    val defaults = com.example.data.model.AndroidListConfig()
    assertEquals(68, defaults.iconSizeDp)
    assertEquals(2.0f, defaults.textScale, 0.001f)

    val clampedLow = com.example.data.model.AndroidListConfig(iconSizeDp = 10, textScale = 0.2f).sanitized()
    assertEquals(com.example.data.model.AndroidListConfig.MIN_ICON_SIZE_DP, clampedLow.iconSizeDp)
    assertEquals(com.example.data.model.AndroidListConfig.MIN_TEXT_SCALE, clampedLow.textScale, 0.001f)

    val clampedHigh = com.example.data.model.AndroidListConfig(iconSizeDp = 500, textScale = 9.0f).sanitized()
    assertEquals(com.example.data.model.AndroidListConfig.MAX_ICON_SIZE_DP, clampedHigh.iconSizeDp)
    assertEquals(com.example.data.model.AndroidListConfig.MAX_TEXT_SCALE, clampedHigh.textScale, 0.001f)
  }

  @Test
  fun `validateWebDavConfig supports both HTTP and HTTPS and rejects invalid inputs`() {
    val httpsOk = com.example.data.model.validateWebDavConfig(
      serverUrl = " https://cloud.example.com:8443/remote.php/dav/files/ana/ ",
      username = " ana ",
      password = "secret"
    )
    assertTrue(httpsOk.isSuccess)
    assertEquals("https://cloud.example.com:8443/remote.php/dav/files/ana/", httpsOk.getOrThrow().serverUrl)
    assertEquals("ana", httpsOk.getOrThrow().username)

    val httpOk = com.example.data.model.validateWebDavConfig(
      serverUrl = "http://192.168.1.116:8080/dav/",
      username = "",
      password = ""
    )
    assertTrue(httpOk.isSuccess)

    val badScheme = com.example.data.model.validateWebDavConfig(
      serverUrl = "ftp://example.com/dav",
      username = "ana",
      password = "secret"
    )
    assertTrue(badScheme.isFailure)

    val passWithoutUser = com.example.data.model.validateWebDavConfig(
      serverUrl = "https://cloud.example.com/dav",
      username = "",
      password = "secret"
    )
    assertTrue(passWithoutUser.isFailure)
  }

  @Test
  fun `android search results place pinned elements ahead of higher usage unpinned items`() {
    val highUsageUnpinned = com.example.data.model.AndroidSearchResult.AppItem(
      app = com.example.data.model.InstalledApp("com.high", "Main", "HighUsage"),
      usageCount = 99,
      lastUsedMs = 9000L,
      isPinned = false
    )
    val lowUsagePinned = com.example.data.model.AndroidSearchResult.AppItem(
      app = com.example.data.model.InstalledApp("com.pinned", "Main", "PinnedApp"),
      usageCount = 1,
      lastUsedMs = 100L,
      isPinned = true
    )

    val sorted = listOf(highUsageUnpinned, lowUsagePinned).sortedWith(
      compareByDescending<com.example.data.model.AndroidSearchResult> { it.isPinned }
        .thenByDescending { it.usageCount }
        .thenBy { it.sortLabel }
    )

    assertEquals("app:com.pinned", sorted[0].usageKey)
    assertEquals("app:com.high", sorted[1].usageKey)
  }

  @Test
  fun `serializeAndroidUiJson and parseAndroidUiJson round-trip pinned elements and sizes`() {
    val config = com.example.data.model.AndroidListConfig(iconSizeDp = 84, textScale = 2.5f)
    val pinned = setOf("app:org.telegram.messenger", "contact:phone:600111222", "shortcut:com.whatsapp:chat_1")

    val json = com.example.data.repository.DashboardRepository.serializeAndroidUiJson(config, pinned)
    assertTrue(json.contains("\"iconSizeDp\": 84"))
    assertTrue(json.contains("\"textScale\": 2.5"))
    assertTrue(json.contains("app:org.telegram.messenger"))

    val (restoredCfg, restoredPins) = com.example.data.repository.DashboardRepository.parseAndroidUiJson(json)
    assertEquals(84, restoredCfg?.iconSizeDp)
    assertEquals(2.5f, restoredCfg?.textScale ?: 0f, 0.001f)
    assertEquals(pinned, restoredPins)

    // Invalid JSON fails safely returning nulls without throwing
    val (badCfg, badPins) = com.example.data.repository.DashboardRepository.parseAndroidUiJson("{ invalid json")
    assertEquals(null, badCfg)
    assertEquals(null, badPins)
  }

  @Test
  fun `internal browser matches only same origin webdav server URLs for credentials`() {
    val serverHttps = "https://cloud.example.com/dav/"
    assertTrue(
      com.example.ui.components.InternalBrowserNetworkHelper.isSameWebDavOrigin(
        "https://cloud.example.com:443/dav/Notas/index.html",
        serverHttps
      )
    )
    assertTrue(
      !com.example.ui.components.InternalBrowserNetworkHelper.isSameWebDavOrigin(
        "https://evil.example.com/dav/",
        serverHttps
      )
    )
    assertTrue(
      !com.example.ui.components.InternalBrowserNetworkHelper.isSameWebDavOrigin(
        "http://cloud.example.com/dav/",
        serverHttps
      )
    )
    assertTrue(
      com.example.ui.components.InternalBrowserNetworkHelper.isSameWebDavHostName(
        "cloud.example.com",
        serverHttps
      )
    )
  }

  @Test
  fun `internal browser parses MIME charset and builds PROPFIND html listing`() {
    val (mime, charset) = com.example.ui.components.InternalBrowserNetworkHelper.parseMimeAndCharset(
      "text/html; charset=utf-8",
      "https://cloud.example.com/dav/index.html"
    )
    assertEquals("text/html", mime)
    assertEquals("utf-8", charset)

    val xml = """
      <D:multistatus xmlns:D="DAV:">
        <D:response><D:href>/dav/Notas/</D:href></D:response>
        <D:response><D:href>/dav/Notas/todo.html</D:href></D:response>
      </D:multistatus>
    """.trimIndent()
    val html = com.example.ui.components.InternalBrowserNetworkHelper.buildPropfindDirectoryHtml(
      "https://cloud.example.com/dav/Notas/",
      xml
    )
    assertTrue(html != null && html.contains("todo.html") && !html.contains(">Notas/<"))
  }

  @Test
  fun `chat timeline reverses for bottom-first display and resolves date jump target`() {
    val messages = listOf(
      com.example.data.model.ChatMessage(id = "m1", dataDate = "2026-12-01", text = "Primero", timeText = "09:00"),
      com.example.data.model.ChatMessage(id = "m2", dataDate = "2026-12-01", text = "Segundo", timeText = "10:00"),
      com.example.data.model.ChatMessage(id = "m3", dataDate = "2026-12-09", text = "Ultimo", timeText = "12:00")
    )

    val timeline = com.example.ui.components.ChatTimelineHelper.buildChronologicalTimeline(messages)
    assertEquals(5, timeline.size)

    val reversed = timeline.asReversed()
    val firstBottomItem = reversed[0] as com.example.ui.components.ChatTimelineEntry.Bubble
    assertEquals("m3", firstBottomItem.message.id)

    val dec1JumpIdx = com.example.ui.components.ChatTimelineHelper.findDateJumpTargetIndexInReversed(reversed, "2026-12-01")
    assertEquals(2, dec1JumpIdx)
    val jumpedBubble = reversed[dec1JumpIdx] as com.example.ui.components.ChatTimelineEntry.Bubble
    assertEquals("m2", jumpedBubble.message.id)
  }

  @Test
  fun `chat message multiselect toggles ids and prunes deleted messages`() {
    var selected = emptySet<String>()
    selected = com.example.ui.components.ChatTimelineHelper.toggleMessageSelection(selected, "m1")
    selected = com.example.ui.components.ChatTimelineHelper.toggleMessageSelection(selected, "m3")
    assertEquals(setOf("m1", "m3"), selected)

    // Toggling already selected id removes it
    selected = com.example.ui.components.ChatTimelineHelper.toggleMessageSelection(selected, "m1")
    assertEquals(setOf("m3"), selected)

    // Pruning keeps only IDs still existing in message list
    selected = com.example.ui.components.ChatTimelineHelper.toggleMessageSelection(selected, "m_gone")
    val remaining = listOf(
      com.example.data.model.ChatMessage(id = "m2", dataDate = "2026-12-01", text = "Dos", timeText = "10:00"),
      com.example.data.model.ChatMessage(id = "m3", dataDate = "2026-12-09", text = "Tres", timeText = "12:00")
    )
    assertEquals(setOf("m3"), com.example.ui.components.ChatTimelineHelper.pruneSelection(selected, remaining))
  }
}
