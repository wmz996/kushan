package com.kushan.ai

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptsTest {

    private val chatgpt = Sites.byId("chatgpt")!!

    @Test
    fun sendScriptEmbedsQuotedText() {
        val tricky = "他说\"你好\"\n第二行\t结束"
        val script = Scripts.send(chatgpt, tricky)
        assertTrue(script.contains(JSONObject.quote(tricky)))
        assertTrue(script.contains("#prompt-textarea"))
        assertTrue(script.contains("button[data-testid='send-button']"))
    }

    @Test
    fun collectScriptCarriesSelectors() {
        val script = Scripts.collect(chatgpt)
        assertTrue(script.contains("data-message-author-role"))
        assertTrue(script.contains("stop-button"))
    }

    @Test
    fun genericAdapterIsUsedForUnknownHost() {
        val adapter = Sites.find("https://unknown.example.org/x")
        assertTrue(adapter.id == "generic")
    }

    @Test
    fun knownHostsMatchWithSubdomain() {
        assertTrue(Sites.find("https://chatgpt.com/c/1").id == "chatgpt")
        assertTrue(Sites.find("https://www.kimi.com/chat").id == "kimi")
        assertTrue(Sites.find("https://gemini.google.com/app").id == "gemini")
    }
}
