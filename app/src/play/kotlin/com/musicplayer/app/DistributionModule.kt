package com.musicplayer.app

import com.musicplayer.core.billing.NoBillingPremiumAccess
import com.musicplayer.core.billing.PremiumAccess
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Variante Play: Google Play Billing (compra única) entra na F5; até lá, sem billing. */
@Module
@InstallIn(SingletonComponent::class)
object DistributionModule {
    @Provides @Singleton fun premiumAccess(): PremiumAccess = NoBillingPremiumAccess()
}
