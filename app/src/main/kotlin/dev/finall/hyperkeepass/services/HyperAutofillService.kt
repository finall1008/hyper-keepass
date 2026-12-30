package dev.finall.hyperkeepass.services

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.inline.InlinePresentationSpec
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.MainActivity
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.EntryDraft
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class ParsedAutofillFields(
    val usernameId: AutofillId?,
    val passwordId: AutofillId?,
    val webDomain: String?,
    val packageName: String?,
    val usernameValue: String?,
    val passwordValue: String?,
)

class HyperAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val parsed = parseStructure(structure)
        val targetIds = listOfNotNull(parsed.usernameId, parsed.passwordId)
        if (targetIds.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val app = HyperKeePassApp.from(this)
        app.vaultRepository.checkAutoLockIfExpired()

        val inlineRequest = request.inlineSuggestionsRequest

        if (!app.vaultRepository.isUnlocked) {
            val unlockHint = when (app.biometricStore.boundMethod(app.settings.current.lastDatabaseUri)) {
                QuickUnlockMethod.BIOMETRIC -> "点击指纹解锁"
                QuickUnlockMethod.DEVICE_CREDENTIAL -> "点击锁屏密码解锁"
                QuickUnlockMethod.NONE -> "点击解锁"
            }
            callback.onSuccess(
                buildLockedFillResponse(
                    context = this,
                    parsed = parsed,
                    targetIds = targetIds,
                    inlineRequest = inlineRequest,
                    fallbackSubtitle = unlockHint,
                ),
            )
            return
        }

        callback.onSuccess(
            buildUnlockedFillResponse(
                context = this,
                app = app,
                parsed = parsed,
                inlineRequest = inlineRequest,
            ),
        )
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        val parsed = parseStructure(structure)
        val app = HyperKeePassApp.from(this)
        if (!app.vaultRepository.isUnlocked || parsed.passwordValue.isNullOrBlank()) {
            callback.onSuccess()
            return
        }
        val title = parsed.webDomain?.removePrefix("www.") ?: parsed.packageName ?: "保存的账号"
        val url = parsed.webDomain?.let { "https://$it" } ?: parsed.packageName?.let { "androidapp://$it" }.orEmpty()
        CoroutineScope(Dispatchers.IO).launch {
            app.vaultRepository.saveEntry(
                EntryDraft(
                    title = title,
                    username = parsed.usernameValue.orEmpty(),
                    password = parsed.passwordValue,
                    url = url,
                ),
            )
            callback.onSuccess()
        }
    }

    companion object {
        private const val REQUEST_CODE_UNLOCK = 1001
        private const val REQUEST_CODE_PICKER = 1002
        private const val REQUEST_CODE_INLINE_ATTRIBUTION_BASE = 2000
        private const val DATASET_ID_PICKER = "hyperpass_picker"

        internal fun buildLockedFillResponse(
            context: Context,
            parsed: ParsedAutofillFields,
            targetIds: List<AutofillId>,
            inlineRequest: InlineSuggestionsRequest?,
            fallbackSubtitle: String = "点击解锁",
        ): FillResponse {
            val inlineToken = AutofillInlineRequestCache.put(inlineRequest)
            val unlockSpec = AutofillPresentations.specForSlot(inlineRequest, 0)
            val pi = PendingIntent.getActivity(
                context,
                REQUEST_CODE_UNLOCK,
                createAuthIntent(
                    context = context,
                    parsed = parsed,
                    mode = AutofillAuthActivity.MODE_UNLOCK_RESPONSE,
                    inlineRequestToken = inlineToken,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val presentations = AutofillPresentations.buildPresentations(
                context = context,
                title = "解锁 HyperPass 自动填充",
                subtitle = parsed.webDomain ?: parsed.packageName ?: fallbackSubtitle,
                inlineSpec = unlockSpec,
                attribution = unlockSpec?.let {
                    createInlineAttributionPendingIntent(context, REQUEST_CODE_INLINE_ATTRIBUTION_BASE)
                },
            )
            return FillResponse.Builder()
                .setAuthentication(targetIds.toTypedArray(), pi.intentSender, presentations)
                .build()
        }

        internal fun buildUnlockedFillResponse(
            context: Context,
            app: HyperKeePassApp,
            parsed: ParsedAutofillFields,
            inlineRequest: InlineSuggestionsRequest?,
        ): FillResponse {
            val responseBuilder = FillResponse.Builder()
            val matches = app.vaultRepository.findMatchingEntries(parsed.webDomain, parsed.packageName)
            val inlinePlan = InlineSlotPlanner.planMatched(
                totalMatches = matches.size,
                maxSuggestionCount = inlineRequest?.maxSuggestionCount ?: 0,
                specCount = inlineRequest?.inlinePresentationSpecs?.size ?: 0,
            )

            if (inlinePlan.matchedDatasetCount > 0) {
                matches.take(inlinePlan.matchedDatasetCount).forEachIndexed { index, entry ->
                    val inlineSpec = if (index < inlinePlan.matchedInlineCount) {
                        AutofillPresentations.specForSlot(inlineRequest, index)
                    } else {
                        null
                    }
                    responseBuilder.addDataset(
                        buildDataset(
                            context = context,
                            entry = entry,
                            userId = parsed.usernameId,
                            passId = parsed.passwordId,
                            inlineSpec = inlineSpec,
                            attributionRequestCode = REQUEST_CODE_INLINE_ATTRIBUTION_BASE + index,
                        ),
                    )
                }
                val top = matches.first()
                if (app.settings.current.autoCopyTotpOnFill && top.totp != null) {
                    val code = TotpEngine.generate(top.totp)
                    ClipboardHelper.copySensitive(
                        context,
                        "OTP ${top.title}",
                        code.code,
                        app.settings.current.clipboardClearSeconds,
                    )
                }
            }

            if (inlinePlan.includePickerDataset) {
                val pickerSlot = inlinePlan.pickerInlineSlotIndex
                val pickerSpec = pickerSlot?.let { AutofillPresentations.specForSlot(inlineRequest, it) }
                val pickerSubtitle = if (inlinePlan.matchedDatasetCount == 0) {
                    parsed.webDomain ?: parsed.packageName ?: "浏览密码库"
                } else {
                    "浏览密码库"
                }
                responseBuilder.addDataset(
                    buildPickerDataset(
                        context = context,
                        parsed = parsed,
                        subtitle = pickerSubtitle,
                        inlineSpec = pickerSpec,
                        attributionRequestCode = REQUEST_CODE_INLINE_ATTRIBUTION_BASE + (pickerSlot ?: InlineSlotPlanner.MAX_MATCHED_DATASETS),
                    ),
                )
            }

            if (parsed.passwordId != null) {
                val saveIds = listOfNotNull(parsed.usernameId, parsed.passwordId).toTypedArray()
                val saveType = if (parsed.usernameId != null) {
                    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
                } else {
                    SaveInfo.SAVE_DATA_TYPE_PASSWORD
                }
                responseBuilder.setSaveInfo(SaveInfo.Builder(saveType, saveIds).build())
            }

            return responseBuilder.build()
        }

        private fun buildDataset(
            context: Context,
            entry: VaultEntry,
            userId: AutofillId?,
            passId: AutofillId?,
            inlineSpec: InlinePresentationSpec?,
            attributionRequestCode: Int,
        ): Dataset {
            val (label, sub) = AutofillPresentations.formatEntryLabels(entry)
            val presentations = AutofillPresentations.buildPresentations(
                context = context,
                title = label,
                subtitle = sub,
                inlineSpec = inlineSpec,
                attribution = inlineSpec?.let { createInlineAttributionPendingIntent(context, attributionRequestCode) },
            )
            val builder = Dataset.Builder(presentations)
                .setId(entry.id.toString())
            userId?.let {
                builder.setField(it, Field.Builder().setValue(AutofillValue.forText(entry.username)).build())
            }
            passId?.let {
                builder.setField(it, Field.Builder().setValue(AutofillValue.forText(entry.password)).build())
            }
            return builder.build()
        }

        private fun buildPickerDataset(
            context: Context,
            parsed: ParsedAutofillFields,
            subtitle: String,
            inlineSpec: InlinePresentationSpec?,
            attributionRequestCode: Int,
        ): Dataset {
            val pi = PendingIntent.getActivity(
                context,
                REQUEST_CODE_PICKER,
                createAuthIntent(
                    context = context,
                    parsed = parsed,
                    mode = AutofillAuthActivity.MODE_PICK_DATASET,
                    inlineRequestToken = null,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val presentations = AutofillPresentations.buildPresentations(
                context = context,
                title = "在 HyperPass 中选择账号",
                subtitle = subtitle,
                inlineSpec = inlineSpec,
                attribution = inlineSpec?.let { createInlineAttributionPendingIntent(context, attributionRequestCode) },
            )
            val emptyField = Field.Builder().build()
            val builder = Dataset.Builder(presentations)
                .setId(DATASET_ID_PICKER)
            parsed.usernameId?.let { builder.setField(it, emptyField) }
            parsed.passwordId?.let { builder.setField(it, emptyField) }
            builder.setAuthentication(pi.intentSender)
            return builder.build()
        }

        private fun createAuthIntent(
            context: Context,
            parsed: ParsedAutofillFields,
            mode: String,
            inlineRequestToken: String?,
        ): Intent =
            Intent(context, AutofillAuthActivity::class.java).apply {
                putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, parsed.usernameId)
                putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
                putExtra(AutofillAuthActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
                putExtra(AutofillAuthActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
                putExtra(AutofillAuthActivity.EXTRA_AUTH_MODE, mode)
                if (inlineRequestToken != null) {
                    putExtra(AutofillAuthActivity.EXTRA_INLINE_REQUEST_TOKEN, inlineRequestToken)
                }
            }

        private fun createInlineAttributionPendingIntent(context: Context, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun parseStructure(structure: AssistStructure): ParsedAutofillFields {
            var usernameId: AutofillId? = null
            var passwordId: AutofillId? = null
            var webDomain: String? = null
            var usernameVal: String? = null
            var passwordVal: String? = null
            val pkg = structure.activityComponent?.packageName

            fun walk(node: AssistStructure.ViewNode) {
                if (webDomain.isNullOrBlank() && !node.webDomain.isNullOrBlank()) {
                    webDomain = node.webDomain
                }
                val id = node.autofillId
                val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
                val idEntry = node.idEntry?.lowercase().orEmpty()
                val hintText = node.hint?.lowercase().orEmpty()
                val htmlAttrs = node.htmlInfo?.attributes?.associate { it.first.lowercase() to it.second.lowercase() }.orEmpty()
                val inputType = node.inputType

                val isPassword = hints.any { it.contains("password") } ||
                    htmlAttrs["type"] == "password" ||
                    idEntry.contains("pass") ||
                    hintText.contains("密码") ||
                    hintText.contains("password") ||
                    ((inputType and 0xFFF) in setOf(0x81, 0x91, 0xE1, 0x12))

                val isUsername = !isPassword && (
                    hints.any { it == View.AUTOFILL_HINT_USERNAME || it == View.AUTOFILL_HINT_EMAIL_ADDRESS || it.contains("user") || it.contains("email") || it.contains("phone") } ||
                        htmlAttrs["type"] in setOf("email", "tel", "username") ||
                        idEntry.contains("user") || idEntry.contains("email") || idEntry.contains("account") || idEntry.contains("login") ||
                        hintText.contains("账号") || hintText.contains("邮箱") || hintText.contains("手机号") || hintText.contains("username") || hintText.contains("email")
                    )

                if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
                    if (isPassword && passwordId == null) {
                        passwordId = id
                        passwordVal = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                    } else if (isUsername && usernameId == null) {
                        usernameId = id
                        usernameVal = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                    }
                }
                for (i in 0 until node.childCount) {
                    walk(node.getChildAt(i))
                }
            }

            for (i in 0 until structure.windowNodeCount) {
                walk(structure.getWindowNodeAt(i).rootViewNode)
            }
            return ParsedAutofillFields(
                usernameId = usernameId,
                passwordId = passwordId,
                webDomain = webDomain,
                packageName = pkg,
                usernameValue = usernameVal,
                passwordValue = passwordVal,
            )
        }
    }
}
