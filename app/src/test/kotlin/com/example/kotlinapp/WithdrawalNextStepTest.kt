package com.example.kotlinapp

import com.example.kotlinapp.data.model.WithdrawalRequest
import com.example.kotlinapp.data.model.nextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WithdrawalNextStepTest {
    @Test
    fun pendingRequestPrioritizesOnlyTheOwner() {
        val request = WithdrawalRequest(responseExpiresAt = 1000L)
        assertTrue(request.nextStep(owner = true).requiresAction)
        assertFalse(request.nextStep(owner = false).requiresAction)
        assertEquals(1000L, request.nextStep(owner = true).deadline)
    }

    @Test
    fun reschedulingPromptsOnlyTheAssignedParticipant() {
        val request = WithdrawalRequest(
            status = "ACEPTADA",
            reschedule = mapOf("state" to "PENDIENTE", "requires" to "REQUESTER", "expiresAt" to 2000L),
        )
        assertFalse(request.nextStep(owner = true).requiresAction)
        assertTrue(request.nextStep(owner = false).requiresAction)
        assertEquals(2000L, request.nextStep(owner = false).deadline)
    }

    @Test
    fun handoffStopsPromptingSomeoneWhoAlreadyConfirmed() {
        val request = WithdrawalRequest(
            status = "ACEPTADA",
            passValidatedAt = 1000L,
            authorConfirmedAt = 2000L,
        )
        assertFalse(request.nextStep(owner = true).requiresAction)
        assertTrue(request.nextStep(owner = false).requiresAction)
        assertFalse(request.copy(status = "COMPLETADA").nextStep(owner = false).requiresAction)
    }
}
