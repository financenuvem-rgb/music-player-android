package com.musicplayer.app

import com.musicplayer.core.billing.NoBillingPremiumAccess
import com.musicplayer.core.billing.PremiumAccess
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Variante APK: canal futuro, sem pagamento próprio nem servidor de licenças (decisão consolidada). */
@Module
@InstallIn(SingletonComponent::class)
object DistributionModule {
    @Provides @Singleton fun premiumAccess(): PremiumAccess = NoBillingPremiumAccess()
}
