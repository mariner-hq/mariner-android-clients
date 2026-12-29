package blue.mariner.mariner.core.testing

import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.OnBackCompletedFallback

/** Per-screen dispatcher for exercising the same Back handlers as a system gesture. */
class BackDispatcherFixture : NavigationEventDispatcherOwner {
    private val input = object : NavigationEventInput() {
        fun press() = dispatchOnBackCompleted()
    }

    var nativeBacks = 0
        private set

    override val navigationEventDispatcher = NavigationEventDispatcher(
        object : OnBackCompletedFallback {
            override fun onBackCompletedFallback() {
                nativeBacks += 1
            }
        }
    ).apply { addInput(input) }

    fun pressBack() = input.press()
}
