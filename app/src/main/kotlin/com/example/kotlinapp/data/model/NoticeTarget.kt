package com.example.kotlinapp.data.model

internal const val OPEN_NOTIFICATIONS = "openNotifications"
internal const val NOTICE_REQUEST = "noticeRequestId"
internal const val NOTICE_CASE = "noticeCaseId"
internal const val NOTICE_RECIPIENT = "noticeRecipientId"
internal const val NOTICE_ID = "noticeId"

internal data class NoticeTarget(
    val requestId: String? = null,
    val caseId: String? = null,
    val recipientId: String? = null,
    val id: String? = null,
) {
    val route: String
        get() = when {
            caseId != null -> "support/$caseId"
            requestId != null -> "request/$requestId"
            else -> "notifications"
        }
}

private val noticeIdPattern = Regex("[A-Za-z0-9_-]{1,128}")

internal fun noticeId(value: String?): String? = value?.takeIf(noticeIdPattern::matches)
