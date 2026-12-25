package com.nguyennquan.rr2autofarmer.automation

data class TransitionRecord(val from: GameState, val to: GameState, val reason: String, val atMs: Long)

class IllegalTransitionException(from: GameState, to: GameState) :
    IllegalStateException("Không được chuyển từ $from sang $to")

/** Giữ trạng thái hiện tại, chỉ cho đi theo [Transitions]. Chỉ một coroutine của engine được gọi lớp này. */
class GameStateMachine(
    private val onTransition: (TransitionRecord) -> Unit = {},
    private val now: () -> Long,
) {
    var current: GameState = GameState.IDLE
        private set
    private var enteredAt = now()
    private var retries = 0
    private val records = ArrayDeque<TransitionRecord>()

    fun transition(to: GameState, reason: String) {
        if (to !in Transitions.from(current)) throw IllegalTransitionException(current, to)
        val record = TransitionRecord(current, to, reason, now())
        current = to
        enteredAt = record.atMs
        retries = 0
        records.addLast(record)
        if (records.size > HISTORY) records.removeFirst()
        onTransition(record)
    }

    fun timeInStateMs(): Long = now() - enteredAt

    /** Ghi nhận thêm một lần thử lại ở trạng thái hiện tại và trả về tổng số lần. */
    fun countRetry(): Int = ++retries

    fun history(): List<TransitionRecord> = records.toList()

    private companion object {
        const val HISTORY = 200
    }
}
