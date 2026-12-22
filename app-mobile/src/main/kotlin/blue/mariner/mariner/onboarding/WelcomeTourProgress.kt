package blue.mariner.mariner.onboarding

/**
 * Pure five-step welcome-tour progress with keyboard/RTL direction mapping.
 * [snapshot] returns a fresh copy for immutable Compose state updates.
 */
class WelcomeTourProgress(stepCount: Int = DEFAULT_STEP_COUNT) {
    val stepCount: Int = stepCount.coerceAtLeast(1)
    var stepIndex: Int = 0
        private set

    val stepNumber: Int
        get() = stepIndex + 1

    val isLastStep: Boolean
        get() = stepIndex >= stepCount - 1

    /** Advances one step, returning true when the final step should finish. */
    fun next(): Boolean {
        if (isLastStep) return true
        stepIndex += 1
        return false
    }

    fun back() {
        if (stepIndex > 0) stepIndex -= 1
    }

    fun reset() {
        stepIndex = 0
    }

    fun snapshot(): WelcomeTourProgress = WelcomeTourProgress(stepCount).also { copy ->
        copy.stepIndex = stepIndex.coerceIn(0, stepCount - 1)
    }

    /**
     * Maps hardware arrow keys with RTL mirroring and Escape to a tour
     * command. Forward on the last step finishes.
     */
    fun command(key: Key, isRightToLeft: Boolean): Command = when (key) {
        Key.Escape -> Command.Finish
        Key.LeftArrow -> if (isRightToLeft) forwardCommand() else Command.Back
        Key.RightArrow -> if (isRightToLeft) Command.Back else forwardCommand()
    }

    private fun forwardCommand(): Command = if (isLastStep) Command.Finish else Command.Next

    enum class Key {
        LeftArrow,
        RightArrow,
        Escape
    }

    enum class Command {
        Next,
        Back,
        Finish
    }

    companion object {
        const val DEFAULT_STEP_COUNT = 5
    }
}
