package dev.finall.hyperkeepass

import android.app.Application
import android.content.Context
import dev.finall.hyperkeepass.vault.AppSettings
import dev.finall.hyperkeepass.vault.BiometricVaultStore
import dev.finall.hyperkeepass.vault.KotpassVaultRepository
import dev.finall.hyperkeepass.vault.OneDriveSyncClient

class HyperKeePassApp : Application() {

    lateinit var settings: AppSettings
        private set

    lateinit var biometricStore: BiometricVaultStore
        private set

    lateinit var oneDriveClient: OneDriveSyncClient
        private set

    lateinit var vaultRepository: KotpassVaultRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        biometricStore = BiometricVaultStore(this)
        oneDriveClient = OneDriveSyncClient(this)
        vaultRepository = KotpassVaultRepository(this, settings, oneDriveClient)
    }

    companion object {
        fun from(context: Context): HyperKeePassApp =
            context.applicationContext as HyperKeePassApp
    }
}
