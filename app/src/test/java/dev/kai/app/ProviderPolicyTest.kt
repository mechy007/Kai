package dev.kai.app

import com.google.common.truth.Truth.assertThat
import dev.kai.app.policy.AccessMethod
import dev.kai.app.policy.BillingState
import dev.kai.app.policy.FreeOnlyProviderPolicy
import dev.kai.app.policy.ProviderRouteRecord
import dev.kai.app.policy.QuotaHealth
import dev.kai.app.policy.RouteClass
import dev.kai.app.policy.TermsState
import org.junit.Test

class ProviderPolicyTest {

    private val now = 1_765_000_000_000L

    private fun baseEligibleRoute() = ProviderRouteRecord(
        id = "route-1",
        providerName = "Local Test",
        modelId = "gemma-local",
        routeClass = RouteClass.CONVERSATION,
        accessMethod = AccessMethod.LOCAL_INFERENCE,
        billingState = BillingState.ZERO_ADDITIONAL_COST,
        termsState = TermsState.ALLOWED,
        dataDestination = "On-device only",
        dataRetentionSummary = "Session-only",
        capabilitiesTested = true,
        quotaHealth = QuotaHealth.HEALTHY,
        verifiedAtEpochMs = now - 10_000L,
        expiresAtEpochMs = now + 86_400_000L,
        enabled = true
    )

    @Test
    fun eligibleFreeRoutePassesAndIncludesDisclosure() {
        val result = FreeOnlyProviderPolicy.evaluate(baseEligibleRoute(), now)
        assertThat(result.eligible).isTrue()
        assertThat(result.reasons).isEmpty()
        assertThat(result.disclosureSummary).contains("On-device only")
    }

    @Test
    fun paidOrFreeWebUiOrExpiredRoutesFailClosed() {
        val paid = baseEligibleRoute().copy(billingState = BillingState.PAID)
        val webUi = baseEligibleRoute().copy(accessMethod = AccessMethod.FREE_WEB_UI)
        val expired = baseEligibleRoute().copy(expiresAtEpochMs = now - 1L)
        val exhausted = baseEligibleRoute().copy(quotaHealth = QuotaHealth.EXHAUSTED)

        assertThat(FreeOnlyProviderPolicy.evaluate(paid, now).eligible).isFalse()
        assertThat(FreeOnlyProviderPolicy.evaluate(webUi, now).eligible).isFalse()
        assertThat(FreeOnlyProviderPolicy.evaluate(expired, now).eligible).isFalse()
        assertThat(FreeOnlyProviderPolicy.evaluate(exhausted, now).eligible).isFalse()
        assertThat(
            FreeOnlyProviderPolicy.selectEligibleRoute(
                listOf(paid, webUi, expired, exhausted),
                RouteClass.CONVERSATION,
                now
            )
        ).isNull()
    }
}
