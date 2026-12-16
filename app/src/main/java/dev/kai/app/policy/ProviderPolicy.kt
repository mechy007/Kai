package dev.kai.app.policy

/**
 * Route purpose classes (Blueprint §5.5).
 */
enum class RouteClass {
    CONVERSATION,
    PLANNING,
    CODING,
    RESEARCH,
    VISION,
    SUMMARISATION,
    LOCAL_INFERENCE
}

/**
 * Distinct access methods that must never be conflated (Blueprint §5.6).
 */
enum class AccessMethod {
    OFFICIAL_API,
    OFFICIAL_APP_SESSION,
    FREE_WEB_UI,
    FREE_API_CREDITS,
    TRIAL,
    BUNDLED_SUBSCRIPTION,
    OPEN_WEIGHTS,
    LOCAL_INFERENCE,
    UNKNOWN
}

enum class BillingState {
    ZERO_ADDITIONAL_COST,
    PAID,
    METERED_CREDITS,
    UNKNOWN
}

enum class TermsState {
    ALLOWED,
    RESTRICTED_NO_AUTOMATION,
    EXPIRED,
    UNKNOWN
}

enum class QuotaHealth {
    HEALTHY,
    LOW,
    EXHAUSTED,
    UNKNOWN
}

/**
 * Canonical provider/model route record with mandatory cost, terms, and data-destination metadata.
 */
data class ProviderRouteRecord(
    val id: String,
    val providerName: String,
    val modelId: String,
    val routeClass: RouteClass,
    val accessMethod: AccessMethod,
    val billingState: BillingState,
    val termsState: TermsState,
    val dataDestination: String,
    val dataRetentionSummary: String,
    val capabilitiesTested: Boolean,
    val quotaHealth: QuotaHealth,
    val verifiedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val enabled: Boolean
)

data class EligibilityResult(
    val eligible: Boolean,
    val reasons: List<String>,
    val disclosureSummary: String
)

/**
 * Fail-closed free-only model/provider eligibility gate (Blueprint §5.5–5.6).
 * Never silently substitutes a paid, expired, or unverified route.
 */
object FreeOnlyProviderPolicy {

    fun evaluate(route: ProviderRouteRecord, nowEpochMs: Long): EligibilityResult {
        val reasons = buildList {
            if (!route.enabled) add("Route disabled by user")
            if (route.accessMethod == AccessMethod.UNKNOWN) add("Access method unknown")
            if (route.accessMethod == AccessMethod.FREE_WEB_UI) {
                add("Free web UI is not an eligible automated API route")
            }
            if (route.accessMethod == AccessMethod.TRIAL || route.accessMethod == AccessMethod.FREE_API_CREDITS) {
                add("Temporary trial/credit routes require explicit non-automatic review")
            }
            if (route.billingState != BillingState.ZERO_ADDITIONAL_COST) {
                add("Billing state is ${route.billingState}, not ZERO_ADDITIONAL_COST")
            }
            if (route.termsState != TermsState.ALLOWED) {
                add("Terms state is ${route.termsState}")
            }
            if (route.dataDestination.isBlank() || route.dataRetentionSummary.isBlank()) {
                add("Data destination or retention disclosure missing")
            }
            if (!route.capabilitiesTested) {
                add("Model capabilities and context limits not yet tested")
            }
            if (route.quotaHealth == QuotaHealth.EXHAUSTED) {
                add("Quota exhausted")
            }
            if (route.expiresAtEpochMs <= nowEpochMs || route.verifiedAtEpochMs > nowEpochMs) {
                add("Verification timestamp expired or invalid")
            }
        }
        val disclosure = "${route.providerName} (${route.modelId}) · ${route.accessMethod.name} · " +
            "Destination: ${route.dataDestination.ifBlank { "unknown" }} · " +
            "Retention: ${route.dataRetentionSummary.ifBlank { "unknown" }}"
        return EligibilityResult(
            eligible = reasons.isEmpty(),
            reasons = reasons,
            disclosureSummary = disclosure
        )
    }

    /**
     * Selects the first eligible route for [routeClass] without silent paid or cross-provider substitution.
     */
    fun selectEligibleRoute(
        routes: List<ProviderRouteRecord>,
        routeClass: RouteClass,
        nowEpochMs: Long
    ): ProviderRouteRecord? = routes
        .filter { it.routeClass == routeClass }
        .firstOrNull { evaluate(it, nowEpochMs).eligible }
}
