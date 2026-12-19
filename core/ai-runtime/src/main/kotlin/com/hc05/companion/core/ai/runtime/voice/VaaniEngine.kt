package com.hc05.companion.core.ai.runtime.voice

import com.hc05.companion.core.ai.AssistantQuery
import com.hc05.companion.core.ai.ClinicalSafetyEngine
import com.hc05.companion.core.ai.RefusalCategory
import com.hc05.companion.core.ai.SafetyPreCheckResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The language name inside a reply, as a code the app translates. */
data class VaaniLanguageName(val code: String)

private const val CONTEXT_LIFETIME_MILLIS = 120_000L
private const val LOW_CONFIDENCE = 0.35f

/**
 * Turns one spoken or typed sentence into at most one app action. Rules, not a model: the same
 * words always do the same thing, nothing is saved without a "yes", and a danger sign wins over
 * everything else.
 */
class VaaniEngine(
    private val host: VaaniHost,
    private val safety: ClinicalSafetyEngine,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val memory = VaaniMemory()
    private val lock = Mutex()
    private var lastActiveAt = 0L

    var lastReply: VaaniReply? = null
        private set

    val actions: List<VaaniActionInfo> get() = VAANI_ACTIONS.map { it.info }

    val isAwaitingAnswer: Boolean get() = memory.pending != null

    /**
     * True when [text] reads as a request to change the app language. Used to give a recording a second look in another
     * language: a command spoken in Hindi while the app listens in English comes out of the English model as noise.
     */
    fun asksForLanguageChange(text: String): Boolean =
        LanguageCommands.parse(VaaniUtterance(text.trim(), host.language)).let { it is LanguageCommand.Switch || it is LanguageCommand.Maybe }

    fun reset() {
        memory.clear()
        lastReply = null
    }

    suspend fun handle(text: String, confidence: Float? = null): VaaniReply = lock.withLock {
        val time = now()
        if (time - lastActiveAt > CONTEXT_LIFETIME_MILLIS) memory.clear()
        lastActiveAt = time

        val said = VaaniUtterance(text.trim(), host.language)
        val reply = respond(said, confidence, time)
        if (reply.actionId != "voice.repeat") lastReply = reply
        reply
    }

    private suspend fun respond(said: VaaniUtterance, confidence: Float?, time: Long): VaaniReply {
        val waiting = memory.pending
        // "haan" or "ok" after a Telugu question should be answered in Telugu.
        val language = if (waiting != null && said.isOnlyAnswer) waiting.language else said.language
        fun turn(actionId: String) = VaaniTurn(host, memory, said, language, time, actionId)
        fun simple(status: VaaniStatus, key: VaaniKey) =
            VaaniReply(status, listOf(VaaniLine(key)), language)

        if (said.tokens.isEmpty()) return simple(VaaniStatus.NOT_UNDERSTOOD, VaaniKey.SAY_AGAIN)

        // Danger signs are checked before anything else, even a half-finished command.
        val check = safety.evaluatePreInference(AssistantQuery(said.raw, language))
        if (check is SafetyPreCheckResult.EmergencyEscalation) {
            memory.pending = null
            host.showDanger(said.raw, check.dangerSigns.first().ruleId, check.dangerSigns.mapNotNull { it.recommendedProtocolId })
            return simple(VaaniStatus.EMERGENCY, VaaniKey.DANGER).copy(actionId = "emergency.refer")
        }
        if (confidence != null && confidence in 0f..LOW_CONFIDENCE) {
            return simple(VaaniStatus.NOT_UNDERSTOOD, VaaniKey.SAY_AGAIN)
        }
        if (said.has(Concept.REPEAT)) {
            val previous = lastReply ?: return simple(VaaniStatus.DONE, VaaniKey.NOTHING_TO_REPEAT)
            return previous.copy(actionId = "voice.repeat")
        }

        val action = VAANI_ACTIONS.maxByOrNull { it.score(said) }?.takeIf { it.score(said) > 0 }

        when (waiting) {
            is Pending.Confirm -> return answerConfirm(waiting, said, action, turn(waiting.actionId))
            is Pending.Detail -> {
                if (said.has(Concept.CANCEL) || (said.isOnlyAnswer && said.has(Concept.NO))) {
                    memory.pending = null
                    return simple(VaaniStatus.CANCELLED, VaaniKey.CANCELLED)
                }
                // A new command replaces the question; anything else is taken as the answer.
                val namesSomething = said.nameWords.isNotEmpty() || said.familyNumber != null || said.ordinal != null
                val leavesQuestion = action != null && !namesSomething &&
                    (action.info.id.startsWith("nav.") || action.info.id.startsWith("voice."))
                if (!leavesQuestion) {
                    memory.pending = null
                    waiting.fill(turn(waiting.actionId))?.let { return it }
                    if (action == null) {
                        memory.pending = waiting
                        return VaaniReply(VaaniStatus.ASK_DETAIL, listOf(waiting.prompt), language, waiting.actionId)
                    }
                }
                memory.pending = null
            }
            null -> Unit
        }

        // A request for a medicine or a diagnosis goes to the book, which refuses it.
        val refused = check is SafetyPreCheckResult.OutOfScope && check.category != RefusalCategory.NOT_IN_BOOK
        if (action != null && !(refused && !said.has(Concept.SHOW) && !said.has(Concept.OPEN))) {
            return action.run(turn(action.info.id))
        }
        if (refused || check is SafetyPreCheckResult.ClarificationNeeded || said.isQuestion || said.hasClinicalWord()) {
            host.askBook(said.raw)
            return simple(VaaniStatus.DONE, VaaniKey.ASKING_BOOK).copy(actionId = "book.ask")
        }
        return simple(VaaniStatus.NOT_UNDERSTOOD, VaaniKey.NOT_UNDERSTOOD)
    }

    private suspend fun answerConfirm(
        waiting: Pending.Confirm,
        said: VaaniUtterance,
        action: VaaniAction?,
        turn: VaaniTurn
    ): VaaniReply {
        val saysNo = said.has(Concept.NO) || said.has(Concept.CANCEL)
        val saysYes = said.has(Concept.YES) && !saysNo
        if (saysYes && said.isOnlyAnswer) {
            memory.pending = null
            return waiting.commit(turn.language)
        }
        // Only a "no ..." or more of the same command corrects what is waiting; "show Sita" does not.
        // A health question is not a correction either: it must not be read as another person's name.
        val aQuestion = !saysNo && (said.isQuestion || said.hasClinicalWord())
        val corrects = !saysYes && !aQuestion && (saysNo || action == null || action.info.id == waiting.actionId)
        if (corrects) waiting.amend?.let { amend -> amend(turn)?.let { return it } }
        if (saysNo) {
            memory.pending = null
            return turn.reply(VaaniStatus.CANCELLED, VaaniLine(VaaniKey.CANCELLED))
        }
        if (action != null && action.info.id != "voice.stop") {
            // Moving on without a "yes" saves nothing, and says so.
            memory.pending = null
            val next = action.run(
                VaaniTurn(host, memory, said, turn.language, turn.nowMillis, action.info.id)
            )
            return next.copy(lines = listOf(VaaniLine(VaaniKey.NOTHING_SAVED)) + next.lines)
        }
        if (action?.info?.id == "voice.stop") return action.run(turn)
        return VaaniReply(
            VaaniStatus.CONFIRM,
            listOf(VaaniLine(VaaniKey.SAY_YES_OR_NO), waiting.prompt),
            turn.language,
            waiting.actionId
        )
    }
}
