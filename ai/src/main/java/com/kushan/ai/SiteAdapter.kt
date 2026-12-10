package com.kushan.ai

import java.net.URI

/**
 * 一个 AI 站点的适配描述。选择器按优先级排列，脚本会取第一个命中且可见的元素。
 * 站点改版时只改这一张表，不用动业务代码。
 */
data class SiteAdapter(
    val id: String,
    val name: String,
    val hosts: List<String>,
    val homeUrl: String,
    val composer: List<String>,
    val send: List<String>,
    val reply: List<String>,
    val streaming: List<String>,
    val color: Int
)

object Sites {

    private const val C_CHATGPT = 0xFF10A37F.toInt()
    private const val C_CLAUDE = 0xFFD97757.toInt()
    private const val C_GEMINI = 0xFF4285F4.toInt()
    private const val C_KIMI = 0xFF1F1F1F.toInt()
    private const val C_DEEPSEEK = 0xFF4D6BFE.toInt()
    private const val C_DOUBAO = 0xFF1664FF.toInt()
    private const val C_GROK = 0xFF111111.toInt()
    private const val C_PERPLEXITY = 0xFF20808D.toInt()
    private const val C_GENERIC = 0xFF6FD3B6.toInt()

    private val GENERIC_COMPOSER = listOf(
        "textarea[placeholder]",
        "div[contenteditable='true'][role='textbox']",
        "div[contenteditable='true']",
        "[role='textbox']",
        "textarea"
    )

    private val GENERIC_SEND = listOf(
        "button[type='submit']",
        "button[data-testid*='send']",
        "button[aria-label*='Send']",
        "button[aria-label*='发送']",
        "button[class*='send']",
        "div[role='button'][class*='send']"
    )

    private val GENERIC_STOP = listOf(
        "button[data-testid='stop-button']",
        "button[aria-label*='Stop']",
        "button[aria-label*='停止']",
        "button[class*='stop']"
    )

    val generic = SiteAdapter(
        id = "generic",
        name = "通用页面",
        hosts = emptyList(),
        homeUrl = "",
        composer = GENERIC_COMPOSER,
        send = GENERIC_SEND,
        reply = listOf(".markdown", ".prose", "article", "[class*='message']", "main"),
        streaming = GENERIC_STOP,
        color = C_GENERIC
    )

    val all: List<SiteAdapter> = listOf(
        SiteAdapter(
            id = "chatgpt",
            name = "ChatGPT",
            hosts = listOf("chatgpt.com", "chat.openai.com"),
            homeUrl = "https://chatgpt.com/",
            composer = listOf("#prompt-textarea", "div[contenteditable='true']", "textarea"),
            send = listOf(
                "button[data-testid='send-button']",
                "#composer-submit-button",
                "button[aria-label*='Send']",
                "button[aria-label*='发送']"
            ),
            reply = listOf(
                "[data-message-author-role='assistant'] .markdown",
                "[data-message-author-role='assistant']",
                "article .markdown"
            ),
            streaming = listOf("button[data-testid='stop-button']", "button[aria-label*='Stop']"),
            color = C_CHATGPT
        ),
        SiteAdapter(
            id = "claude",
            name = "Claude",
            hosts = listOf("claude.ai"),
            homeUrl = "https://claude.ai/new",
            composer = listOf("div.ProseMirror[contenteditable='true']", "div[contenteditable='true']"),
            send = listOf(
                "button[aria-label*='Send']",
                "button[aria-label*='发送']",
                "button[type='submit']"
            ),
            reply = listOf(
                "div.font-claude-message",
                "[data-testid='chat-message-content']",
                "div[data-is-streaming] .prose"
            ),
            streaming = listOf("button[aria-label*='Stop']", "button[aria-label*='停止']"),
            color = C_CLAUDE
        ),
        SiteAdapter(
            id = "gemini",
            name = "Gemini",
            hosts = listOf("gemini.google.com"),
            homeUrl = "https://gemini.google.com/app",
            composer = listOf(
                "rich-textarea div[contenteditable='true']",
                "div.ql-editor",
                "div[contenteditable='true']"
            ),
            send = listOf(
                "button.send-button",
                "button[aria-label*='Send']",
                "button[aria-label*='发送']"
            ),
            reply = listOf("message-content", "div.markdown", ".model-response-text"),
            streaming = listOf("button[aria-label*='Stop']", ".stop-icon"),
            color = C_GEMINI
        ),
        SiteAdapter(
            id = "kimi",
            name = "Kimi",
            hosts = listOf("kimi.com", "kimi.moonshot.cn"),
            homeUrl = "https://www.kimi.com/",
            composer = listOf("div[contenteditable='true']", "textarea"),
            send = listOf("div[class*='send']", "button[class*='send']", "button[type='submit']"),
            reply = listOf(".markdown", "[class*='segment-content']", "[class*='message-content']"),
            streaming = listOf("div[class*='stop']", "button[class*='stop']"),
            color = C_KIMI
        ),
        SiteAdapter(
            id = "deepseek",
            name = "DeepSeek",
            hosts = listOf("chat.deepseek.com"),
            homeUrl = "https://chat.deepseek.com/",
            composer = listOf("textarea#chat-input", "textarea"),
            send = listOf(
                "div[role='button'][class*='send']",
                "button[class*='send']",
                "button[type='submit']"
            ),
            reply = listOf(".ds-markdown", "[class*='markdown']"),
            streaming = listOf("[class*='stop']"),
            color = C_DEEPSEEK
        ),
        SiteAdapter(
            id = "doubao",
            name = "豆包",
            hosts = listOf("doubao.com"),
            homeUrl = "https://www.doubao.com/chat/",
            composer = listOf("textarea", "div[contenteditable='true']"),
            send = listOf(
                "button[data-testid*='send']",
                "[class*='send-btn']",
                "button[type='submit']"
            ),
            reply = listOf("[data-testid='message_text_content']", "[class*='markdown']"),
            streaming = listOf("[class*='stop']"),
            color = C_DOUBAO
        ),
        SiteAdapter(
            id = "grok",
            name = "Grok",
            hosts = listOf("grok.com", "x.com"),
            homeUrl = "https://grok.com/",
            composer = listOf("textarea", "div[contenteditable='true']"),
            send = listOf("button[type='submit']", "button[aria-label*='Send']", "button[aria-label*='Submit']"),
            reply = listOf(".prose", "[class*='message'] .markdown"),
            streaming = listOf("button[aria-label*='Stop']"),
            color = C_GROK
        ),
        SiteAdapter(
            id = "perplexity",
            name = "Perplexity",
            hosts = listOf("perplexity.ai", "www.perplexity.ai"),
            homeUrl = "https://www.perplexity.ai/",
            composer = listOf("div[contenteditable='true']", "textarea"),
            send = listOf("button[aria-label*='Submit']", "button[type='submit']"),
            reply = listOf("[data-testid='answer']", ".prose"),
            streaming = listOf("button[aria-label*='Stop']"),
            color = C_PERPLEXITY
        )
    )

    fun byId(id: String): SiteAdapter? = all.firstOrNull { it.id == id }

    /** 按域名匹配，匹配不到返回通用适配器。 */
    fun find(url: String): SiteAdapter {
        val host = try {
            URI(url).host?.lowercase() ?: return generic
        } catch (e: Exception) {
            return generic
        }
        if (host.isEmpty()) return generic
        return all.firstOrNull { adapter ->
            adapter.hosts.any { h -> host == h || host.endsWith(".$h") }
        } ?: generic
    }

    fun homePages(): List<SiteAdapter> = all.filter { it.homeUrl.isNotEmpty() }
}
