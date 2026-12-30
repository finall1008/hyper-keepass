package dev.finall.hyperkeepass.services

import dev.finall.hyperkeepass.vault.VaultEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

class AutofillPresentationsTest {

    @Test
    fun resolveSpecIndexHonorsMaxCountAndReusesLastSpec() {
        assertNull(InlineSlotPlanner.resolveSpecIndex(slotIndex = 0, maxSuggestionCount = 0, specCount = 2))
        assertNull(InlineSlotPlanner.resolveSpecIndex(slotIndex = 0, maxSuggestionCount = 3, specCount = 0))
        assertNull(InlineSlotPlanner.resolveSpecIndex(slotIndex = -1, maxSuggestionCount = 3, specCount = 2))

        // Within both maxSuggestionCount and specCount
        assertEquals(0, InlineSlotPlanner.resolveSpecIndex(slotIndex = 0, maxSuggestionCount = 5, specCount = 2))
        assertEquals(1, InlineSlotPlanner.resolveSpecIndex(slotIndex = 1, maxSuggestionCount = 5, specCount = 2))
        // Exceeds specCount but within maxSuggestionCount -> reuses last spec
        assertEquals(1, InlineSlotPlanner.resolveSpecIndex(slotIndex = 2, maxSuggestionCount = 5, specCount = 2))
        assertEquals(1, InlineSlotPlanner.resolveSpecIndex(slotIndex = 4, maxSuggestionCount = 5, specCount = 2))
        // Reaches maxSuggestionCount boundary -> null
        assertNull(InlineSlotPlanner.resolveSpecIndex(slotIndex = 5, maxSuggestionCount = 5, specCount = 2))

        // Unlimited maxSuggestionCount (Int.MAX_VALUE)
        assertEquals(0, InlineSlotPlanner.resolveSpecIndex(slotIndex = 0, maxSuggestionCount = Int.MAX_VALUE, specCount = 1))
        assertEquals(0, InlineSlotPlanner.resolveSpecIndex(slotIndex = 6, maxSuggestionCount = Int.MAX_VALUE, specCount = 1))
    }

    @Test
    fun planMatchedHandlesEmptyMatchesWithAndWithoutInlineSupport() {
        val withInline = InlineSlotPlanner.planMatched(totalMatches = 0, maxSuggestionCount = 3, specCount = 1)
        assertEquals(0, withInline.matchedDatasetCount)
        assertEquals(0, withInline.matchedInlineCount)
        assertTrue(withInline.includePickerDataset)
        assertTrue(withInline.includePickerInline)
        assertEquals(0, withInline.pickerInlineSlotIndex)

        val noInline = InlineSlotPlanner.planMatched(totalMatches = 0, maxSuggestionCount = 0, specCount = 0)
        assertEquals(0, noInline.matchedDatasetCount)
        assertEquals(0, noInline.matchedInlineCount)
        assertTrue(noInline.includePickerDataset)
        assertFalse(noInline.includePickerInline)
        assertNull(noInline.pickerInlineSlotIndex)
    }

    @Test
    fun planMatchedPrioritizesMatchedEntriesAndAddsPickerInlineOnlyWhenCapacityRemains() {
        // 3 matches, capacity 1 -> 1 matched inline, picker stays dropdown-only
        val tight = InlineSlotPlanner.planMatched(totalMatches = 3, maxSuggestionCount = 1, specCount = 2)
        assertEquals(3, tight.matchedDatasetCount)
        assertEquals(1, tight.matchedInlineCount)
        assertTrue(tight.includePickerDataset)
        assertFalse(tight.includePickerInline)
        assertNull(tight.pickerInlineSlotIndex)

        // 3 matches, capacity 3 -> 3 matched inline, no room left for picker inline
        val exact = InlineSlotPlanner.planMatched(totalMatches = 3, maxSuggestionCount = 3, specCount = 2)
        assertEquals(3, exact.matchedDatasetCount)
        assertEquals(3, exact.matchedInlineCount)
        assertTrue(exact.includePickerDataset)
        assertFalse(exact.includePickerInline)
        assertNull(exact.pickerInlineSlotIndex)

        // 3 matches, capacity 4 -> 3 matched inline + picker at slot 3
        val spare = InlineSlotPlanner.planMatched(totalMatches = 3, maxSuggestionCount = 4, specCount = 2)
        assertEquals(3, spare.matchedDatasetCount)
        assertEquals(3, spare.matchedInlineCount)
        assertTrue(spare.includePickerDataset)
        assertTrue(spare.includePickerInline)
        assertEquals(3, spare.pickerInlineSlotIndex)

        // 10 matches capped at 6 datasets, unlimited inline -> 6 matched inline + picker at slot 6
        val cappedUnlimited = InlineSlotPlanner.planMatched(
            totalMatches = 10,
            maxSuggestionCount = Int.MAX_VALUE,
            specCount = 1,
        )
        assertEquals(InlineSlotPlanner.MAX_MATCHED_DATASETS, cappedUnlimited.matchedDatasetCount)
        assertEquals(InlineSlotPlanner.MAX_MATCHED_DATASETS, cappedUnlimited.matchedInlineCount)
        assertTrue(cappedUnlimited.includePickerDataset)
        assertTrue(cappedUnlimited.includePickerInline)
        assertEquals(InlineSlotPlanner.MAX_MATCHED_DATASETS, cappedUnlimited.pickerInlineSlotIndex)
    }

    @Test
    fun formatEntryLabelsAvoidsDuplicateSubtitleAndHandlesFallbacks() {
        val full = sampleEntry(title = "GitHub", username = "alice@example.com", url = "https://github.com")
        assertEquals("GitHub" to "alice@example.com", AutofillPresentations.formatEntryLabels(full))

        val noTitle = sampleEntry(title = "", username = "alice@example.com", url = "https://github.com")
        assertEquals("alice@example.com" to "", AutofillPresentations.formatEntryLabels(noTitle))

        val noUsername = sampleEntry(title = "Corp", username = "", url = "https://sso.corp.example")
        assertEquals("Corp" to "https://sso.corp.example", AutofillPresentations.formatEntryLabels(noUsername))

        val sameTitleAndUser = sampleEntry(title = "bob@example.com", username = "bob@example.com", url = "")
        assertEquals("bob@example.com" to "", AutofillPresentations.formatEntryLabels(sameTitleAndUser))

        val empty = sampleEntry(title = "", username = "", url = "")
        assertEquals("HyperPass 账号" to "", AutofillPresentations.formatEntryLabels(empty))
    }

    @Test
    fun autofillRemoteViewsLayoutUsesOnlyAllowedRemoteViewWidgets() {
        val allowedRemoteViewTags = setOf(
            "LinearLayout",
            "RelativeLayout",
            "FrameLayout",
            "GridLayout",
            "TextView",
            "ImageView",
            "Button",
            "CheckBox",
            "RadioButton",
            "ProgressBar",
            "ImageButton",
            "ViewStub",
            "ViewFlipper",
            "Chronometer",
            "AnalogClock",
            "TextClock",
        )
        val layoutFile = resolveResFile("layout/item_autofill_suggestion.xml")
        assertTrue("Expected layout file at ${layoutFile.absolutePath}", layoutFile.isFile)

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(layoutFile)
        val elements = doc.getElementsByTagName("*")
        assertTrue("Layout must contain elements", elements.length > 0)
        for (i in 0 until elements.length) {
            val tag = elements.item(i).nodeName
            assertTrue(
                "Tag <$tag> in item_autofill_suggestion.xml is not an allowed @RemoteView widget",
                tag in allowedRemoteViewTags,
            )
        }
    }

    @Test
    fun autofillServiceXmlEnablesInlineSuggestions() {
        val xmlFile = resolveResFile("xml/autofill_service.xml")
        assertTrue("Expected autofill_service.xml at ${xmlFile.absolutePath}", xmlFile.isFile)

        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(xmlFile)
        val root = doc.documentElement
        assertEquals("autofill-service", root.nodeName)
        val supportsInline = root.getAttributeNS("http://schemas.android.com/apk/res/android", "supportsInlineSuggestions")
        assertEquals("true", supportsInline)
    }

    @Test
    fun inlineRequestCacheHandlesNullAndBlankTokensSafely() {
        AutofillInlineRequestCache.clear()
        assertNull(AutofillInlineRequestCache.put(null))
        assertNull(AutofillInlineRequestCache.get(null))
        assertNull(AutofillInlineRequestCache.get(""))
        assertNull(AutofillInlineRequestCache.get("   "))
        assertNull(AutofillInlineRequestCache.remove("nonexistent"))
    }

    @Test
    fun boundedTokenCacheStoresRetrievesRemovesAndEvictsLru() {
        val cache = BoundedTokenCache<String>(maxEntries = 3)
        val t1 = cache.put("req-1")!!
        val t2 = cache.put("req-2")!!
        val t3 = cache.put("req-3")!!

        // Touch t1 so t2 becomes least-recently used
        assertEquals("req-1", cache.get(t1))

        val t4 = cache.put("req-4")!!
        assertNull(cache.get(t2))
        assertEquals("req-1", cache.get(t1))
        assertEquals("req-3", cache.get(t3))
        assertEquals("req-4", cache.get(t4))

        assertEquals("req-3", cache.remove(t3))
        assertNull(cache.get(t3))
    }

    private fun resolveResFile(relativePath: String): File {
        val direct = File("src/main/res/$relativePath")
        if (direct.exists()) return direct
        return File("app/src/main/res/$relativePath")
    }

    private fun sampleEntry(title: String, username: String, url: String): VaultEntry =
        VaultEntry(
            id = UUID.randomUUID(),
            groupId = UUID.randomUUID(),
            groupName = "Root",
            title = title,
            username = username,
            password = "secret",
            url = url,
            notes = "",
            otpUri = null,
            totp = null,
            passkey = null,
            customFields = emptyMap(),
            modifiedAtMillis = 0L,
        )
}
