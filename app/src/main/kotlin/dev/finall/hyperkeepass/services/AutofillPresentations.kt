package dev.finall.hyperkeepass.services

import android.app.PendingIntent
import android.content.Context
import android.graphics.BlendMode
import android.graphics.drawable.Icon
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.util.Log
import android.view.View
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import dev.finall.hyperkeepass.R
import dev.finall.hyperkeepass.vault.VaultEntry
import java.util.UUID

internal class BoundedTokenCache<T : Any>(private val maxEntries: Int) {
    private val entries = LinkedHashMap<String, T>(maxEntries, 0.75f, true)

    @Synchronized
    fun put(value: T?): String? {
        if (value == null) return null
        val token = UUID.randomUUID().toString()
        entries[token] = value
        while (entries.size > maxEntries) {
            val eldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldestKey)
        }
        return token
    }

    @Synchronized
    fun get(token: String?): T? {
        if (token.isNullOrBlank()) return null
        return entries[token]
    }

    @Synchronized
    fun remove(token: String?): T? {
        if (token.isNullOrBlank()) return null
        return entries.remove(token)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

/**
 * In-process bounded cache for [InlineSuggestionsRequest] instances keyed by opaque token.
 * Avoids parceling large IME style Bundles across PendingIntent IPC while allowing
 * [AutofillAuthActivity] to build inline presentations for an unlocked [android.service.autofill.FillResponse].
 */
object AutofillInlineRequestCache {
    internal const val MAX_ENTRIES = 8
    private val cache = BoundedTokenCache<InlineSuggestionsRequest>(MAX_ENTRIES)

    fun put(request: InlineSuggestionsRequest?): String? = cache.put(request)
    fun get(token: String?): InlineSuggestionsRequest? = cache.get(token)
    fun remove(token: String?): InlineSuggestionsRequest? = cache.remove(token)
    fun clear() = cache.clear()
}

data class MatchedInlinePlan(
    val matchedDatasetCount: Int,
    val matchedInlineCount: Int,
    val includePickerDataset: Boolean,
    val includePickerInline: Boolean,
) {
    val pickerInlineSlotIndex: Int?
        get() = if (includePickerInline) matchedInlineCount else null
}

object InlineSlotPlanner {
    const val MAX_MATCHED_DATASETS = 6

    fun resolveSpecIndex(slotIndex: Int, maxSuggestionCount: Int, specCount: Int): Int? {
        if (slotIndex < 0 || maxSuggestionCount <= 0 || specCount <= 0) return null
        if (slotIndex >= maxSuggestionCount) return null
        return slotIndex.coerceAtMost(specCount - 1)
    }

    fun planMatched(
        totalMatches: Int,
        maxSuggestionCount: Int,
        specCount: Int,
    ): MatchedInlinePlan {
        val safeMatches = totalMatches.coerceAtLeast(0)
        val matchedDatasetCount = safeMatches.coerceAtMost(MAX_MATCHED_DATASETS)
        val canInline = maxSuggestionCount > 0 && specCount > 0

        if (matchedDatasetCount == 0) {
            return MatchedInlinePlan(
                matchedDatasetCount = 0,
                matchedInlineCount = 0,
                includePickerDataset = true,
                includePickerInline = canInline,
            )
        }

        val matchedInlineCount = if (canInline) {
            minOf(matchedDatasetCount, maxSuggestionCount)
        } else {
            0
        }
        val includePickerInline = canInline && matchedInlineCount < maxSuggestionCount

        return MatchedInlinePlan(
            matchedDatasetCount = matchedDatasetCount,
            matchedInlineCount = matchedInlineCount,
            includePickerDataset = true,
            includePickerInline = includePickerInline,
        )
    }
}

object AutofillPresentations {
    private const val TAG = "HyperAutofillUI"

    fun formatEntryLabels(entry: VaultEntry): Pair<String, String> {
        val title = entry.title.ifBlank { entry.username.ifBlank { "HyperPass 账号" } }
        val rawSubtitle = entry.username.ifBlank { entry.url }
        val subtitle = rawSubtitle.takeUnless { it == title }.orEmpty()
        return title to subtitle
    }

    fun specForSlot(request: InlineSuggestionsRequest?, slotIndex: Int): InlinePresentationSpec? {
        if (request == null) return null
        val specs = request.inlinePresentationSpecs
        val idx = InlineSlotPlanner.resolveSpecIndex(
            slotIndex = slotIndex,
            maxSuggestionCount = request.maxSuggestionCount,
            specCount = specs.size,
        ) ?: return null
        return specs[idx]
    }

    fun makeMenuPresentation(
        context: Context,
        title: String,
        subtitle: String,
    ): RemoteViews {
        val safeTitle = title.ifBlank { "HyperPass" }
        val rv = RemoteViews(context.packageName, R.layout.item_autofill_suggestion)
        rv.setTextViewText(R.id.autofill_title, safeTitle)
        if (subtitle.isNotBlank()) {
            rv.setTextViewText(R.id.autofill_subtitle, subtitle)
            rv.setViewVisibility(R.id.autofill_subtitle, View.VISIBLE)
        } else {
            rv.setTextViewText(R.id.autofill_subtitle, "")
            rv.setViewVisibility(R.id.autofill_subtitle, View.GONE)
        }
        return rv
    }

    fun makeInlinePresentation(
        context: Context,
        title: String,
        subtitle: String,
        spec: InlinePresentationSpec?,
        attribution: PendingIntent,
        pinned: Boolean = false,
    ): InlinePresentation? {
        if (spec == null) return null
        val supportedVersions = runCatching { UiVersions.getVersions(spec.style) }.getOrDefault(emptyList())
        if (!supportedVersions.contains(UiVersions.INLINE_UI_VERSION_1)) {
            return null
        }

        val safeTitle = title.ifBlank { "HyperPass" }
        return runCatching {
            val icon = Icon.createWithResource(context, R.drawable.ic_launcher_main).apply {
                setTintBlendMode(BlendMode.DST)
            }
            val contentDescription = if (subtitle.isNotBlank()) "$safeTitle, $subtitle" else safeTitle
            val contentBuilder = InlineSuggestionUi.newContentBuilder(attribution)
                .setTitle(safeTitle)
                .setStartIcon(icon)
                .setContentDescription(contentDescription)
            if (subtitle.isNotBlank()) {
                contentBuilder.setSubtitle(subtitle)
            }
            InlinePresentation(contentBuilder.build().slice, spec, pinned)
        }.onFailure { err ->
            Log.w(TAG, "Failed to build InlinePresentation: ${err.message}")
        }.getOrNull()
    }

    fun buildPresentations(
        context: Context,
        title: String,
        subtitle: String,
        inlineSpec: InlinePresentationSpec? = null,
        attribution: PendingIntent? = null,
        pinned: Boolean = false,
    ): Presentations {
        val builder = Presentations.Builder()
            .setMenuPresentation(makeMenuPresentation(context, title, subtitle))
        if (inlineSpec != null && attribution != null) {
            makeInlinePresentation(
                context = context,
                title = title,
                subtitle = subtitle,
                spec = inlineSpec,
                attribution = attribution,
                pinned = pinned,
            )?.let { builder.setInlinePresentation(it) }
        }
        return builder.build()
    }
}
