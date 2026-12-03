package com.whatsgo.app.engine

import com.whatsgo.app.proto.EventKind
import com.whatsgo.app.proto.MessageEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtoEventSinkTest {
    @Test fun decodesMessageEvent() = runBlocking {
        val received = CompletableDeferred<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val callback = object : NoopLoginCallback() {
                override fun onMessage(
                    chatJID: String, senderJID: String, messageID: String,
                    text: String, timestamp: Long, fromMe: Boolean,
                    quotedID: String, quotedText: String, senderPushName: String,
                    quotedSenderJID: String
                ) {
                    received.complete("$chatJID|$messageID|$text")
                }
            }
            val sink = ProtoEventSink(callback, scope)
            val event = MessageEvent.newBuilder()
                .setChatJid("chat").setMessageId("id").setText("hello").build()
            sink.onEvent(EventKind.MESSAGE_VALUE, event.toByteArray())
            assertEquals("chat|id|hello", withTimeout(5_000) { received.await() })
        } finally {
            scope.cancel()
        }
    }
}
