package com.kushan.core

import com.kushan.core.util.Urls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlsTest {

    @Test
    fun bareDomainBecomesHttps() {
        assertEquals("https://claude.ai", Urls.toUrlOrSearch("claude.ai"))
        assertEquals("https://www.example.com/a/b", Urls.toUrlOrSearch("www.example.com/a/b"))
    }

    @Test
    fun fullUrlIsKeptAsIs() {
        assertEquals("https://x.com/home", Urls.toUrlOrSearch("https://x.com/home"))
        assertEquals("http://192.168.1.2:8080/", Urls.toUrlOrSearch("http://192.168.1.2:8080/"))
    }

    @Test
    fun spacesBecomeSearch() {
        val url = Urls.toUrlOrSearch("安卓 多窗口", "bing")
        assertTrue(url.startsWith("https://www.bing.com/search?q="))
        assertTrue(url.contains("%E5%AE%89%E5%8D%93"))
    }

    @Test
    fun engineSwitchWorks() {
        assertTrue(Urls.toUrlOrSearch("测试", "google").startsWith("https://www.google.com/search?q="))
        assertTrue(Urls.toUrlOrSearch("测试", "baidu").startsWith("https://www.baidu.com/s?wd="))
    }

    @Test
    fun blankStaysBlank() {
        assertEquals("", Urls.toUrlOrSearch("   "))
    }

    @Test
    fun hostParsing() {
        assertEquals("www.example.com", Urls.host("https://www.example.com/a?b=1"))
        assertEquals("", Urls.host("about:blank"))
        assertEquals("example.com", Urls.hostOrTitle("https://www.example.com/a"))
    }

    @Test
    fun httpDetection() {
        assertTrue(Urls.isHttp("https://a.b"))
        assertTrue(Urls.isHttp("http://a.b"))
        assertTrue(!Urls.isHttp("about:blank"))
    }
}
