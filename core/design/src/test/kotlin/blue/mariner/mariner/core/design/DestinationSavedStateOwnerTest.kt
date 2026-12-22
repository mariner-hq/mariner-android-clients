package blue.mariner.mariner.core.design

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DestinationSavedStateOwnerTest {
    @Test
    fun `owner saves and restores its own saved state registry`() {
        val owner = DestinationSavedStateOwner()
        assertEquals(Lifecycle.State.INITIALIZED, owner.lifecycle.currentState)
        owner.savedStateRegistry.registerSavedStateProvider(STATE_KEY) {
            Bundle().apply { putString(VALUE_KEY, "saved") }
        }
        owner.onOwnerAttached()
        assertEquals(Lifecycle.State.CREATED, owner.lifecycle.currentState)

        val restored = DestinationSavedStateOwner(owner.saveState())
        assertEquals(Lifecycle.State.INITIALIZED, restored.lifecycle.currentState)
        assertEquals(
            "saved",
            restored.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY)
                ?.getString(VALUE_KEY)
        )
        restored.onOwnerAttached()
        assertEquals(Lifecycle.State.CREATED, restored.lifecycle.currentState)
        assertNotSame(owner.savedStateRegistry, restored.savedStateRegistry)

        owner.clear()
        assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
        restored.clear()
        assertEquals(Lifecycle.State.DESTROYED, restored.lifecycle.currentState)
    }

    @Test
    fun `scope store isolates entries retains active scopes and preserves pending state`() {
        val createdStates = mutableListOf<String?>()
        val cleared = mutableListOf<String>()
        val pendingState = DestinationSavedStateOwner().run {
            savedStateRegistry.registerSavedStateProvider(STATE_KEY) {
                Bundle().apply { putString(VALUE_KEY, "restored") }
            }
            onOwnerAttached()
            saveState()
        }
        val store = DestinationScopeStore(
            restoredState = Bundle().apply { putBundle("pending", pendingState) },
            createScope = { restored ->
                val value = restored?.let { bundle ->
                    DestinationSavedStateOwner(bundle).savedStateRegistry
                        .consumeRestoredStateForKey(STATE_KEY)
                        ?.getString(VALUE_KEY)
                }
                createdStates += value
                value ?: "fresh"
            },
            saveScope = { value ->
                Bundle().apply { putString(VALUE_KEY, value) }
            },
            clearScope = { value -> cleared += value }
        )

        val first = store.getOrCreate("first")
        val pending = store.getOrCreate("pending")
        assertSame(first, store.getOrCreate("first"))
        assertEquals(listOf(null, "restored"), createdStates)
        assertEquals("fresh", first)
        assertEquals("restored", pending)

        val saved = store.saveState()
        assertEquals("fresh", saved.getBundle("first")?.getString(VALUE_KEY))
        assertEquals("restored", saved.getBundle("pending")?.getString(VALUE_KEY))

        store.retain(setOf("pending"))
        assertEquals(listOf("fresh"), cleared)
        assertEquals("restored", store.getOrCreate("pending"))
        assertNull(saved.getBundle("missing"))

        store.clearAll()
        assertEquals(listOf("fresh", "restored"), cleared)
        assertEquals("fresh", store.getOrCreate("first"))
    }

    private companion object {
        const val STATE_KEY = "destination_state"
        const val VALUE_KEY = "value"
    }
}
