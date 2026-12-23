package com.example.kotlinapp.data.model

internal data class WithdrawalNextStep(
    val message: String,
    val requiresAction: Boolean = false,
    val deadline: Long? = null,
)

internal fun WithdrawalRequest.nextStep(owner: Boolean): WithdrawalNextStep = when (typedStatus) {
    RequestStatus.PENDIENTE -> WithdrawalNextStep(
        message = if (owner) "Acepta o rechaza la solicitud." else "Espera la respuesta de quien ofrece el material.",
        requiresAction = owner,
        deadline = responseExpiresAt,
    )
    RequestStatus.ACEPTADA -> {
        val confirmed = if (owner) authorConfirmedAt != null else requesterConfirmedAt != null
        val proposal = reschedule?.takeIf { it["state"] == "PENDIENTE" }
        when {
            passValidatedAt != null && !confirmed ->
                WithdrawalNextStep(if (owner) "Confirma que entregaste el material." else "Confirma que recibiste el material.", true)
            passValidatedAt != null -> WithdrawalNextStep("Espera la confirmación de la otra persona.")
            proposal != null -> {
                val mustRespond = proposal["requires"] == if (owner) "OWNER" else "REQUESTER"
                WithdrawalNextStep(
                    message = if (mustRespond) "Responde a la propuesta de nueva fecha." else "Espera la respuesta sobre la nueva fecha.",
                    requiresAction = mustRespond,
                    deadline = (proposal["expiresAt"] as? Number)?.toLong(),
                )
            }
            else -> WithdrawalNextStep(
                message = if (owner) "Valida el QR o el código cuando llegue la otra persona."
                    else "Muestra tu QR o código cuando recojas el material.",
                deadline = reservationExpiresAt,
            )
        }
    }
    RequestStatus.COMPLETADA -> WithdrawalNextStep("Consulta el comprobante de aprovechamiento.")
    RequestStatus.VENCIDA -> WithdrawalNextStep("El plazo terminó. Puedes buscar otro material.")
    RequestStatus.RECHAZADA, RequestStatus.CANCELADA -> WithdrawalNextStep("Consulta el motivo y el historial.")
}
