package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.recovery.RecoveryStep

internal object RecoveryHandler : StateHandler {
    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        return when (val step = session.recovery.plan(observation, session.device.online, session.now())) {
            is RecoveryStep.Tap -> Step.Tap(step.target)
            is RecoveryStep.Wait -> Step.Wait(step.ms)
            is RecoveryStep.Resume -> {
                session.statistics.recovered()
                Step.Go(step.state, step.why)
            }
            is RecoveryStep.Relaunch ->
                if (session.recovery.mayRelaunch(session.now())) Step.Go(GameState.LAUNCH_GAME, step.why)
                else Step.Halt(HaltCause.RECOVERY_FAILED, "${HaltCause.RECOVERY_FAILED.name}: ${step.why}")
            is RecoveryStep.Halt -> if (session.settings.dryRunMode && step.resumable) Step.Wait() else Step.Halt(step.cause, step.message, step.resumable)
        }
    }
}
