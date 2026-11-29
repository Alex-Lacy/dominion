package io.github.alexlacy.dominion.core;

/**
 * Claim price formula, ported one-to-one from the design audit (audit/model.py).
 *
 * <pre>
 * price_VP(n) = max(1, P0 * (1 + c ln(1+n)) * (1 + n/F)^alpha * M * D)
 * D = infill discount, finger surcharge or 1 (see {@link ClaimMap#shape})
 * </pre>
 *
 * n = extra claims already owned (the founding claim is free), F = fair share in cells.
 * P0 is solved so a reference player reaches F claims in {@link PriceConfig#hoursToFairShare()} hours.
 * No Minecraft classes here, so it is unit-tested against the audit's numbers.
 */
public final class ClaimPricing {
    private final PriceConfig p;

    public ClaimPricing(PriceConfig p) {
        this.p = p;
    }

    public PriceConfig config() {
        return p;
    }

    public double ramp(int n) {
        return 1.0 + p.rampC() * Math.log1p(n);
    }

    public double sizePressure(int n, double fairShare) {
        return Math.pow(1.0 + n / fairShare, p.alpha());
    }

    /** Share of the price that must come from biomes the player does not own. k = claim number (1 = first extra claim). */
    public double foreignFraction(int k, double fairShare) {
        if (k < p.foreignStartClaim()) {
            return 0.0;
        }
        double x = (k - p.foreignStartClaim()) / (p.foreignTau() * fairShare);
        return p.foreignMin() + (p.foreignMax() - p.foreignMin()) * (1 - Math.exp(-x));
    }

    /** Cell value multiplier M, clamped. */
    public double clampValue(double m) {
        return Math.min(p.valueClampHi(), Math.max(p.valueClampLo(), m));
    }

    public double priceVp(int n, double fairShare, double p0, double cellValue, boolean infill) {
        return priceVp(n, fairShare, p0, cellValue, infill ? ClaimMap.Shape.INFILL : ClaimMap.Shape.PLAIN);
    }

    /** The shape multiplier D: infill is discounted, a one-cell finger costs a little more. */
    public double shapeFactor(ClaimMap.Shape shape) {
        return switch (shape) {
            case INFILL -> p.infillDiscount();
            case FINGER -> p.fingerSurcharge();
            case PLAIN -> 1.0;
        };
    }

    public double priceVp(int n, double fairShare, double p0, double cellValue, ClaimMap.Shape shape) {
        return Math.max(p.minClaimVp(), p0 * ramp(n) * sizePressure(n, fairShare) * clampValue(cellValue) * shapeFactor(shape));
    }

    public double priceVp(int n, double fairShare, double p0) {
        return priceVp(n, fairShare, p0, 1.0, false);
    }

    /** VP gathered per hour of play by the reference player who owns n extra claims. */
    public double incomePerHour(int n) {
        double eff = Math.min(p.efficiencyCap(), 1 + p.efficiencyBeta() * Math.log1p(n));
        return 60.0 * p.gatherShare() * eff;
    }

    /** Hours for the reference player to buy claims 1..round(F), price floor included. */
    public double referenceHours(double fairShare, double p0) {
        double e = p.expectedInfillShare(), ef = p.expectedFingerShare();
        double s = 0.0;
        int upto = (int) Math.round(fairShare);
        for (int n = 0; n < upto; n++) {
            double f = foreignFraction(n + 1, fairShare);
            double vp = (1 - e - ef) * priceVp(n, fairShare, p0) + e * priceVp(n, fairShare, p0, 1.0, ClaimMap.Shape.INFILL)
                    + ef * priceVp(n, fairShare, p0, 1.0, ClaimMap.Shape.FINGER);
            s += vp * (1 + f * (p.tradeMarkup() - 1)) / incomePerHour(n);
        }
        return s;
    }

    /** Solves P0 by bisection. Recompute weekly as F changes with the active player count. */
    public double calibrateP0(double fairShare) {
        double target = p.hoursToFairShare();
        if (referenceHours(fairShare, 0.0) >= target) {
            return 0.0;
        }
        double lo = 0.0, hi = 1.0;
        while (referenceHours(fairShare, hi) < target && hi < 1e9) {
            hi *= 2;
        }
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            if (referenceHours(fairShare, mid) < target) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return (lo + hi) / 2;
    }
}
