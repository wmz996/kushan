package com.kushan.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyParserTest {

    @Test
    fun parsesPlainJson() {
        val outcome = ReplyParser.parseSend("""{"ok":true,"filled":true,"clicked":1}""")
        assertTrue(outcome.ok)
        assertTrue(outcome.filled)
        assertEquals(1, outcome.clicked)
    }

    @Test
    fun parsesDoubleEncodedJson() {
        val inner = """{"ok":true,"text":"第一段\n第二段","count":3,"streaming":false,"approximate":false,"title":"t","url":"https://a.b"}"""
        val raw = JSONObject.quote(inner)
        val outcome = ReplyParser.parseCollect(raw)
        assertTrue(outcome.ok)
        assertEquals("第一段\n第二段", outcome.text)
        assertEquals(3, outcome.count)
        assertFalse(outcome.streaming)
    }

    @Test
    fun nullBecomesFailure() {
        assertFalse(ReplyParser.parseSend(null).ok)
        assertFalse(ReplyParser.parseCollect("null").ok)
        assertFalse(ReplyParser.parseCollect("not json").ok)
    }

    @Test
    fun unknownReasonIsPreserved() {
        val outcome = ReplyParser.parseSend("""{"ok":false,"reason":"no-composer"}""")
        assertEquals("no-composer", outcome.reason)
    }
}
