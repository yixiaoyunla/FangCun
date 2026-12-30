package com.haoren.focusmode.platform

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.service.notification.ZenPolicy
import com.haoren.focusmode.ScenarioConfigActivity
import com.haoren.focusmode.focusIcon
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.model.ScenarioState
import com.haoren.focusmode.model.SoundPolicy
import com.haoren.focusmode.service.ZenConditionProvider

data class RuleSyncResult(
    val ruleIds: Map<String, String>,
    val success: Boolean,
    val message: String,
)

class ZenRuleGateway(context: Context) {
    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)
    private val owner = ComponentName(appContext, ZenConditionProvider::class.java)
    private val configurationActivity = ComponentName(appContext, ScenarioConfigActivity::class.java)

    fun sync(state: ScenarioState, activeModeId: String?): RuleSyncResult {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            return RuleSyncResult(state.ruleIds, false, "未授予勿扰权限，系统规则暂未同步")
        }

        val ruleIds = state.ruleIds.toMutableMap()
        return try {
            val currentRules = notificationManager.automaticZenRules
            val modeIds = state.modes.map { it.id }.toSet()

            ruleIds.keys.filter { it !in modeIds }.forEach { removedModeId ->
                ruleIds[removedModeId]?.let(notificationManager::removeAutomaticZenRule)
                ruleIds.remove(removedModeId)
            }

            state.modes.forEach { mode ->
                val existingRuleId = ruleIds[mode.id]?.takeIf(currentRules::containsKey)
                val conditionId = conditionId(mode)
                val rule = buildRule(mode, conditionId)
                val shouldRecreate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
                    existingRuleId?.let(currentRules::get)?.deviceEffects?.shouldDimWallpaper() == true &&
                    rule.deviceEffects?.shouldDimWallpaper() != true
                if (existingRuleId == null || shouldRecreate) {
                    existingRuleId?.let(notificationManager::removeAutomaticZenRule)
                    val newRuleId = notificationManager.addAutomaticZenRule(rule)
                    ruleIds[mode.id] = newRuleId
                } else {
                    notificationManager.updateAutomaticZenRule(existingRuleId, rule)
                }
            }

            state.modes.forEach { mode ->
                val ruleId = ruleIds[mode.id] ?: return@forEach
                val stateValue = if (mode.id == activeModeId) {
                    Condition.STATE_TRUE
                } else {
                    Condition.STATE_FALSE
                }
                notificationManager.setAutomaticZenRuleState(
                    ruleId,
                    Condition(conditionId(mode), mode.name, stateValue),
                )
            }

            RuleSyncResult(ruleIds, true, "系统勿扰规则已同步")
        } catch (error: RuntimeException) {
            RuleSyncResult(
                ruleIds = ruleIds,
                success = false,
                message = "系统勿扰规则同步失败：${error.javaClass.simpleName}",
            )
        }
    }

    private fun conditionId(mode: ScenarioMode) = zenConditionUri(appContext, mode.id)

    private fun buildRule(mode: ScenarioMode, conditionId: Uri): AutomaticZenRule {
        val policy = buildPolicy(mode)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val builder = AutomaticZenRule.Builder(mode.name, conditionId)
                .setOwner(owner)
                .setIconResId(mode.focusIcon())
                .setConfigurationActivity(configurationActivity)
                .setZenPolicy(policy)
                .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                .setEnabled(true)
                .setType(AutomaticZenRule.TYPE_OTHER)
                .setManualInvocationAllowed(true)
            if (mode.useNightEffects) {
                builder.setDeviceEffects(
                    ZenDeviceEffects.Builder()
                        .setShouldUseNightMode(true)
                        .setShouldSuppressAmbientDisplay(true)
                        .build()
                )
            }
            return builder.build()
        }

        return AutomaticZenRule(
            mode.name,
            owner,
            configurationActivity,
            conditionId,
            policy,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            true,
        )
    }

    private fun buildPolicy(mode: ScenarioMode): ZenPolicy = ZenPolicy.Builder()
        .disallowAllSounds()
        .applySoundPolicy(mode.policy)
        .showInNotificationList(true)
        .showStatusBarIcons(true)
        .showBadges(false)
        .showPeeking(false)
        .showFullScreenIntent(false)
        .showLights(false)
        .build()

    private fun ZenPolicy.Builder.applySoundPolicy(policy: SoundPolicy): ZenPolicy.Builder = apply {
        allowAlarms(policy.allowAlarms)
        allowMedia(policy.allowMedia)
        allowRepeatCallers(policy.allowRepeatCallers)
        allowCalls(
            if (policy.allowCalls) {
                ZenPolicy.PEOPLE_TYPE_CONTACTS
            } else {
                ZenPolicy.PEOPLE_TYPE_NONE
            }
        )
        allowMessages(
            if (policy.allowMessages) {
                ZenPolicy.PEOPLE_TYPE_ANYONE
            } else {
                ZenPolicy.PEOPLE_TYPE_NONE
            }
        )
    }
}
