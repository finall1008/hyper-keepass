package dev.finall.hyperkeepass.services

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.EntryDraft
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

        val responseBuilder = FillResponse.Builder()

        if (!app.vaultRepository.isUnlocked) {
            val authIntent = Intent(this, AutofillAuthActivity::class.java).apply {
                putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, parsed.usernameId)
                putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
                putExtra(AutofillAuthActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
                putExtra(AutofillAuthActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
            }
            val pi = PendingIntent.getActivity(
                this,
                1001,
                authIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val presentation = makePresentation("解锁 HyperPass 自动填充", parsed.webDomain ?: parsed.packageName ?: "点击指纹解锁")
            responseBuilder.setAuthentication(targetIds.toTypedArray(), pi.intentSender, presentation)
            callback.onSuccess(responseBuilder.build())
            return
        }

        val matches = app.vaultRepository.findMatchingEntries(parsed.webDomain, parsed.packageName)
        if (matches.isEmpty()) {
            // Offer a picker / search button to select any entry from the unlocked vault
            val pickIntent = Intent(this, AutofillAuthActivity::class.java).apply {
                putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, parsed.usernameId)
                putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, parsed.passwordId)
                putExtra(AutofillAuthActivity.EXTRA_WEB_DOMAIN, parsed.webDomain)
                putExtra(AutofillAuthActivity.EXTRA_PACKAGE_NAME, parsed.packageName)
            }
            val pi = PendingIntent.getActivity(
                this,
                1002,
                pickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            val datasetBuilder = Dataset.Builder(
                makePresentation("在 HyperPass 中选择账号", parsed.webDomain ?: "浏览密码库"),
            )
            parsed.usernameId?.let { datasetBuilder.setValue(it, null) }
            parsed.passwordId?.let { datasetBuilder.setValue(it, null) }
            datasetBuilder.setAuthentication(pi.intentSender)
            responseBuilder.addDataset(datasetBuilder.build())
        } else {
            matches.take(6).forEach { entry ->
                responseBuilder.addDataset(buildDataset(entry, parsed.usernameId, parsed.passwordId))
            }
            // Auto-copy TOTP of top match if configured
            val top = matches.first()
            if (app.settings.current.autoCopyTotpOnFill && top.totp != null) {
                val code = TotpEngine.generate(top.totp)
                ClipboardHelper.copySensitive(
                    this,
                    "OTP ${top.title}",
                    code.code,
                    app.settings.current.clipboardClearSeconds,
                )
            }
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

        callback.onSuccess(responseBuilder.build())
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

    private fun buildDataset(entry: VaultEntry, userId: AutofillId?, passId: AutofillId?): Dataset {
        val label = entry.title.ifBlank { entry.username.ifBlank { "HyperPass 账号" } }
        val sub = entry.username.ifBlank { entry.url }
        val builder = Dataset.Builder(makePresentation(label, sub))
        userId?.let { builder.setValue(it, AutofillValue.forText(entry.username)) }
        passId?.let { builder.setValue(it, AutofillValue.forText(entry.password)) }
        return builder.build()
    }

    private fun makePresentation(title: String, subtitle: String): RemoteViews {
        val rv = RemoteViews(packageName, android.R.layout.simple_list_item_2)
        rv.setTextViewText(android.R.id.text1, title)
        rv.setTextViewText(android.R.id.text2, subtitle)
        return rv
    }

    companion object {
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
