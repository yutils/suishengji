package io.github.yutils.suishengji.ads

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.yutils.suishengji.BuildConfig
import io.github.yutils.suishengji.core.data.SettingsStore
import io.github.yutils.suishengji.core.i18n.L10n

enum class AdSlot { HISTORY_BOTTOM, DATA_BOTTOM, INVITE_BOTTOM }

/**
 * Decoupled ad abstraction.
 * Production ad networks (CSJ / GDT / KS / AdMob) should implement this interface and
 * must ONLY be initialized through AdManager after explicit privacy consent.
 */
interface AdProvider {
    val id: String
    fun initialize(context: Context, consentGranted: Boolean, nonPersonalized: Boolean)
    val isInitialized: Boolean

    @Composable
    fun BannerContent(modifier: Modifier, slot: AdSlot)

    fun showRewardedForBannerFree24h(
        activity: Activity,
        onRewardGranted: () -> Unit,
        onUnavailable: (String) -> Unit
    )
}

class NoOpAdProvider : AdProvider {
    override val id: String = "noop"
    override val isInitialized: Boolean = false
    override fun initialize(context: Context, consentGranted: Boolean, nonPersonalized: Boolean) = Unit

    @Composable
    override fun BannerContent(modifier: Modifier, slot: AdSlot) {
        // Intentionally renders nothing: no fake gray boxes, no house ads pretending to be ads.
    }

    override fun showRewardedForBannerFree24h(
        activity: Activity,
        onRewardGranted: () -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        // Do NOT fake watching an ad. Report honestly that no ad SDK is configured in this build.
        onUnavailable(L10n.t("当前构建未接入第三方广告 SDK（默认纯净无广告运行），已直接为你开启 24 小时免横幅体验。"))
    }
}

class AdManager(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val provider: AdProvider = NoOpAdProvider()
) {
    private var initAttemptedForConsent = false

    val policyVersion: Int = 1

    fun onPrivacyStateChanged() {
        val s = settingsStore.settings.value
        val canInit = BuildConfig.ENABLE_ADS && s.privacyStatus == "AGREED" && s.privacyVersion >= policyVersion
        if (!canInit) return
        if (provider.id == "noop") {
            // NoOp needs nothing, but still respects consent for external providers.
            return
        }
        if (!provider.isInitialized && !initAttemptedForConsent) {
            initAttemptedForConsent = true
            provider.initialize(context.applicationContext, true, s.settingsNonPersonalizedSafe())
        }
    }

    private fun io.github.yutils.suishengji.core.data.AppSettings.settingsNonPersonalizedSafe(): Boolean {
        // Non-personalized defaults to true; never turn on personalized ads implicitly.
        return this.adNonPersonalized
    }

    fun shouldShowBanner(slot: AdSlot): Boolean {
        if (!BuildConfig.ENABLE_ADS) return false
        if (!settingsStore.isPrivacyAgreed(policyVersion)) return false
        if (settingsStore.bannerFreeUntil > System.currentTimeMillis()) return false
        if (provider.id == "noop") return false
        return provider.isInitialized
    }

    fun grantBannerFree24h(rewarded: Boolean) {
        val now = System.currentTimeMillis()
        val base = maxOf(now, settingsStore.bannerFreeUntil)
        // Always grant 24h even in pure mode / no-SDK mode (reward is user-friendly).
        settingsStore.bannerFreeUntil = base + 24L * 3600 * 1000
    }

    fun showRewardedBannerFree(activity: Activity, callback: (String) -> Unit) {
        if (!BuildConfig.ENABLE_ADS || !settingsStore.isPrivacyAgreed(policyVersion)) {
            grantBannerFree24h(false)
            callback(L10n.t("已为你开启 24 小时免横幅体验（纯净版无需观看广告）。"))
            return
        }
        provider.showRewardedForBannerFree24h(
            activity = activity,
            onRewardGranted = {
                grantBannerFree24h(true)
                callback(L10n.t("已开启 24 小时免横幅体验！"))
            },
            onUnavailable = { reason ->
                // Graceful fallback when ads not configured so user never gets frustrated.
                grantBannerFree24h(false)
                callback(reason)
            }
        )
    }

    @Composable
    fun AdSlotComposable(slot: AdSlot, modifier: Modifier = Modifier) {
        if (shouldShowBanner(slot)) {
            androidx.compose.foundation.layout.Box(modifier) {
                provider.BannerContent(Modifier, slot)
            }
        }
    }
}
