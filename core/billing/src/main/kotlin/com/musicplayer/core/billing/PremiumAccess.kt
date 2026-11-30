package com.musicplayer.core.billing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Acesso Premium atrás de uma interface (seção 24/26). Regra: recursos gratuitos nunca dependem do
 * billing; falha do billing nunca bloqueia o que é gratuito.
 *
 * - Variante `play`: implementação com Google Play Billing entra na F5 (compra única).
 * - Variante `apk`: sem billing, sem servidor de licenças (canal futuro, decisão consolidada).
 */
interface PremiumAccess {
    val isPremium: Flow<Boolean>
    val billingAvailable: Boolean
}

/** Sem billing: usada no APK e, até a F5, também na Play. */
class NoBillingPremiumAccess : PremiumAccess {
    override val isPremium: Flow<Boolean> = flowOf(false)
    override val billingAvailable: Boolean = false
}
