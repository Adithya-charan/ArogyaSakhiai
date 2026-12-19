package com.hc05.companion.anm

import android.content.Context
import com.hc05.companion.network.FileBlobStore
import com.hc05.companion.network.KeystoreVault
import com.hc05.companion.core.p2p.IdentityStore

/** Phones that created their identity before the account store existed adopt the role stored in the protected vault. */
object AccountBootstrap {
    fun run(c: Context) {
        AccountStore.load(c)
        if (AccountStore.role.value != null) return
        Thread {
            runCatching { val store = IdentityStore(KeystoreVault(), FileBlobStore(c.applicationContext)); if (store.exists()) store.load().let { AccountStore.set(c.applicationContext, it.role, it.workerId) } }
        }.start()
    }
}
