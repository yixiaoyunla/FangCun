package com.haoren.focusmode.service

import android.net.Uri
import android.service.notification.Condition
import android.service.notification.ConditionProviderService
import com.haoren.focusmode.platform.ScenarioController
import com.haoren.focusmode.platform.zenConditionUri

class ZenConditionProvider : ConditionProviderService() {
    override fun onConnected() = Unit

    override fun onSubscribe(uri: Uri) {
        publish(uri)
    }

    override fun onUnsubscribe(uri: Uri) = Unit

    override fun onRequestConditions(reason: Int) {
        val snapshot = ScenarioController.get(this).snapshot()
        val conditions = snapshot.state.modes.map { mode ->
            val active = snapshot.resolution.dndModeId(snapshot.state) == mode.id
            val uri = zenConditionUri(this, mode.id)
            Condition(uri, mode.name, if (active) Condition.STATE_TRUE else Condition.STATE_FALSE)
        }
        notifyConditions(*conditions.toTypedArray())
    }

    private fun publish(uri: Uri) {
        val modeId = uri.lastPathSegment
        val snapshot = ScenarioController.get(this).snapshot()
        val active = modeId != null && snapshot.resolution.dndModeId(snapshot.state) == modeId
        val name = snapshot.state.modes.firstOrNull { it.id == modeId }?.name.orEmpty()
        notifyCondition(
            Condition(
                uri,
                name,
                if (active) Condition.STATE_TRUE else Condition.STATE_FALSE,
            )
        )
    }
}
