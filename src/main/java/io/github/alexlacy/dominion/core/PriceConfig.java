package io.github.alexlacy.dominion.core;

/**
 * Claim price constants. Defaults match the audited design config
 * (dominion-design/audit/data/config.json, "price" and "income").
 */
public record PriceConfig(
        double hoursToFairShare,
        double alpha,
        double rampC,
        double valueClampLo,
        double valueClampHi,
        double infillDiscount,
        double expectedInfillShare,
        double fingerSurcharge,
        double expectedFingerShare,
        int foreignStartClaim,
        double foreignMin,
        double foreignMax,
        double foreignTau,
        double tradeMarkup,
        double minClaimVp,
        double gatherShare,
        double efficiencyBeta,
        double efficiencyCap) {

    public static PriceConfig defaults() {
        return new PriceConfig(45, 2.0, 0.25, 0.5, 2.0, 0.8, 0.2, 1.1, 0.1, 3, 0.15, 0.35, 0.25, 1.3, 1.0, 0.4, 0.25, 2.5);
    }
}
