package com.switchtowork.claudify.data.repo

import com.switchtowork.claudify.data.model.AccountDetails
import com.switchtowork.claudify.data.model.Connector
import com.switchtowork.claudify.data.model.MemoryDoc
import com.switchtowork.claudify.data.model.MemorySettings
import com.switchtowork.claudify.data.model.MemoryTopic
import com.switchtowork.claudify.data.model.SkillItem
import com.switchtowork.claudify.data.model.StyleItem
import com.switchtowork.claudify.data.model.OverageInfo
import com.switchtowork.claudify.data.model.SubscriptionInfo
import com.switchtowork.claudify.data.model.UsageInfo
import com.switchtowork.claudify.data.remote.ClaudeException
import com.switchtowork.claudify.data.remote.ClaudeWebClient
import com.switchtowork.claudify.data.settings.AuthMode
import com.switchtowork.claudify.data.settings.SettingsStore

/**
 * Account, plan, usage and connectors. All of it is claude.ai account data, so it needs the cookie
 * sign-in; with an API key the screens say where the equivalent information lives instead.
 */
class AccountRepository(
    private val settings: SettingsStore,
    private val web: ClaudeWebClient,
) {
    private fun requireWeb() {
        if (settings.authMode != AuthMode.COOKIE) {
            throw ClaudeException("This is claude.ai account data — sign in with claude.ai to see it.")
        }
    }

    suspend fun account(): AccountDetails {
        requireWeb()
        return web.getAccount()
    }

    suspend fun subscription(): SubscriptionInfo? {
        requireWeb()
        return web.getSubscription()
    }

    suspend fun usage(): UsageInfo? {
        requireWeb()
        return web.getUsage()
    }

    suspend fun overage(): OverageInfo? {
        requireWeb()
        return web.getOverage()
    }

    suspend fun connectors(): List<Connector> {
        requireWeb()
        return web.listConnectors()
    }

    suspend fun addConnector(name: String, url: String): Connector {
        requireWeb()
        return web.addConnector(name, url)
    }

    suspend fun deleteConnector(uuid: String) {
        requireWeb()
        web.deleteConnector(uuid)
    }

    suspend fun memorySettings(): MemorySettings {
        requireWeb()
        return web.getMemorySettings()
    }

    suspend fun memory(): MemoryDoc? {
        requireWeb()
        return web.getMemory()
    }

    suspend fun memoryTopics(): List<MemoryTopic> {
        requireWeb()
        return web.listMemoryTopics()
    }

    suspend fun readMemoryTopic(path: String): String? {
        requireWeb()
        return web.readMemoryTopic(path)
    }

    suspend fun styles(): List<StyleItem> {
        requireWeb()
        return web.listStyles()
    }

    suspend fun skills(): List<SkillItem> {
        requireWeb()
        return web.listSkills()
    }
}
