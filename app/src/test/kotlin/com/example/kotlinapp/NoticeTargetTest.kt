package com.example.kotlinapp

import com.example.kotlinapp.data.model.NoticeTarget
import com.example.kotlinapp.data.model.noticeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeTargetTest {
    @Test fun caseNoticeOpensSupportDetail() {
        assertEquals("support/case_1", NoticeTarget(caseId = "case_1", requestId = "req_1").route)
    }

    @Test fun requestNoticeOpensWithdrawalDetail() {
        assertEquals("request/req-1", NoticeTarget(requestId = "req-1").route)
    }

    @Test fun plainNoticeOpensInbox() {
        assertEquals("notifications", NoticeTarget().route)
    }

    @Test fun noticeIdsAreValidated() {
        assertEquals("abc_123-XYZ", noticeId("abc_123-XYZ"))
        assertNull(noticeId("../support"))
        assertNull(noticeId("with space"))
        assertNull(noticeId(""))
        assertNull(noticeId(null))
        assertNull(noticeId("a".repeat(129)))
    }
}
