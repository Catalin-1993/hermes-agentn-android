package com.mobilefork.hermesagent.automations

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutomationStoreTest {
    /** The chat, the scheduler and the pages may all ask for it first, on their own threads. */
    @Test
    fun askedForByManyAtOnceItIsOneStore() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val go = CountDownLatch(1)
        val stores = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap<AutomationStore, Boolean>()))
        val askers = List(24) { thread { go.await(); stores += AutomationStore.get(context) } }
        go.countDown()
        askers.forEach { it.join() }
        assertEquals(1, stores.size)
        assertEquals(emptyList<WorkflowRecord>(), stores.single().workflows())
    }
}
