package com.jarvis.assistant.automation

import android.content.Context
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.control.ActionOutcome
import com.jarvis.assistant.control.JarvisControlService
import com.jarvis.assistant.data.model.ChatMessage
import com.jarvis.assistant.data.model.ChatRole
import com.jarvis.assistant.data.repository.JarvisRepository
import com.jarvis.assistant.domain.NavigationAction
import com.jarvis.assistant.network.ApiResult
import com.jarvis.assistant.network.JarvisApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class AndroidAgentPhone(private val context: Context) : AgentPhone {
    private val device = AndroidAutomationDevice(context)

    override fun observe() = JarvisControlService.observe()
    override fun foregroundPackage() = device.foregroundPackage()

    override suspend fun ask(prompt: String): String? = withContext(Dispatchers.IO) {
        val url = JarvisRepository(context).loadSettings().workerUrl.ifBlank { JarvisConfig.DEFAULT_WORKER_URL }
        (JarvisApiClient().sendChat(url, listOf(ChatMessage(role = ChatRole.USER, content = prompt))) as? ApiResult.Success)?.reply
    }

    override suspend fun locate(description: String) = device.locate(description)
    override suspend fun tap(node: ScreenNode) = JarvisControlService.tapNode(node)
    override suspend fun tapText(label: String) = JarvisControlService.verifiedClick(label)
    override suspend fun tapPoint(x: Int, y: Int) = JarvisControlService.tapPercentChecked(x, y)
    override suspend fun type(text: String) = JarvisControlService.verifiedType(text)
    override suspend fun navigate(action: NavigationAction) = JarvisControlService.verifiedNavigate(action)

    override suspend fun openApp(name: String): ActionOutcome {
        val result = device.launch(name)
        return if (result.packageName != null) ActionOutcome.Verified(result.message) else ActionOutcome.Failed(result.message)
    }

    override suspend fun settle() = delay(1_200)
}
