package com.otectus.arsnspells.contract;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Pure quote in final paying units. Rates apply only across a resource boundary. */
public final class StandardQuotePolicy implements QuotePolicy {
    public static final StandardQuotePolicy INSTANCE = new StandardQuotePolicy();

    @Override
    public CostQuote quote(ResourceAmount origin, CostRules rules, CarrierPolicy carrier) {
        return quote(origin, rules, carrier, 1, 1);
    }

    public CostQuote quote(ResourceAmount origin, CostRules rules, CarrierPolicy carrier,
                           double nativeArsMax, double nativeIronsMax) {
        Objects.requireNonNull(origin);
        Objects.requireNonNull(rules);
        Objects.requireNonNull(carrier);
        boolean cross = carrier != CarrierPolicy.NATIVE_ONLY;
        double total = origin.amount() * (cross ? rules.crossCastMultiplier() : 1);
        List<QuoteModifier> modifiers = new ArrayList<>();
        modifiers.add(QuoteModifier.factor(cross ? "cross_cast_multiplier" : "native_cast",
            cross ? "Cross-cast multiplier" : "Native cast", cross ? rules.crossCastMultiplier() : 1));
        if (!Double.isFinite(total) || total > Integer.MAX_VALUE) throw new IllegalArgumentException("Unbounded cast cost");
        ResourceUnit other = opposite(origin.unit());
        if (rules.isUnificationDisabled() || other == null || (rules.isDualCostMode() && !cross)) {
            return new CostQuote(origin, modifiers, List.of(minOneIfPositive(origin.unit(), total, total, rules)), rules.generation());
        }
        if (rules.isDualCostMode()) {
            double originShare = rules.shareFor(origin.unit());
            double crossShare = rules.shareFor(other);
            long originRounded = roundedUnits(total * originShare, rules);
            double remainingOrigin = crossShare <= 0.0d ? 0.0d : Math.max(0.0d, total - originRounded);
            boolean needsConversion = total > 0.0d && crossShare > 0.0d && (remainingOrigin > 0.0d || originRounded == 0L);
            double conversion = needsConversion
                ? conversionRate(origin.unit(), rules, nativeArsMax, nativeIronsMax)
                : inactiveConversionRate(origin.unit(), rules);
            long crossRounded = remainingOrigin <= 0.0d ? 0L : roundedUnits(remainingOrigin * conversion, rules);
            if (total > 0.0d && originRounded == 0L && crossRounded == 0L) {
                if (crossShare > originShare) {
                    crossRounded = 1L;
                } else {
                    originRounded = 1L;
                }
            }
            modifiers.add(QuoteModifier.factor("dual_cost_origin_share", "Origin share", originShare));
            modifiers.add(QuoteModifier.factor("dual_cost_cross_share", "Foreign share", crossShare));
            modifiers.add(QuoteModifier.factor("conversion", "Directional conversion", conversion));
            return new CostQuote(origin, modifiers, List.of(
                new ResourceAmount(origin.unit(), originRounded),
                new ResourceAmount(other, crossRounded)), rules.generation());
        }
        ResourceUnit target = "ars_primary".equals(rules.modeName()) ? ResourceUnit.ARS_MANA : ResourceUnit.IRONS_MANA;
        double rate = target == origin.unit() ? 1.0d
            : (total == 0.0d ? inactiveConversionRate(origin.unit(), rules)
                : conversionRate(origin.unit(), rules, nativeArsMax, nativeIronsMax));
        modifiers.add(QuoteModifier.factor("conversion", "Conversion to paying pool", rate));
        return new CostQuote(origin, modifiers, List.of(minOneIfPositive(target, total * rate, total, rules)), rules.generation());
    }

    private static double conversionRate(ResourceUnit originUnit, CostRules rules,
                                         double nativeArsMax, double nativeIronsMax) {
        if (rules.conversionKind() == ConversionKind.EQUAL_PERCENT) {
            double fromMax = originUnit == ResourceUnit.ARS_MANA ? nativeArsMax : nativeIronsMax;
            double toMax = originUnit == ResourceUnit.ARS_MANA ? nativeIronsMax : nativeArsMax;
            if (!Double.isFinite(fromMax) || !Double.isFinite(toMax) || fromMax <= 0 || toMax <= 0)
                throw new IllegalArgumentException("Equal-percentage pricing requires positive native ceilings");
            return toMax / fromMax;
        }
        return rules.flatRateFrom(originUnit);
    }

    private static double inactiveConversionRate(ResourceUnit originUnit, CostRules rules) {
        return rules.conversionKind() == ConversionKind.EQUAL_PERCENT ? 1.0d : rules.flatRateFrom(originUnit);
    }

    private static long roundedUnits(double amount, CostRules rules) {
        if (!Double.isFinite(amount) || amount > Integer.MAX_VALUE || amount < 0)
            throw new IllegalArgumentException("Unbounded payment leg");
        long rounded = rules.rounding().apply(amount);
        if (rounded > Integer.MAX_VALUE || rounded < 0)
            throw new IllegalArgumentException("Unbounded payment leg");
        return rounded;
    }

    private static ResourceAmount minOneIfPositive(ResourceUnit unit, double amount, double positiveBasis, CostRules rules) {
        long rounded = roundedUnits(amount, rules);
        if (positiveBasis > 0.0d && rounded == 0L) {
            rounded = 1L;
        }
        return new ResourceAmount(unit, rounded);
    }

    private static ResourceUnit opposite(ResourceUnit unit) {
        return unit == ResourceUnit.ARS_MANA ? ResourceUnit.IRONS_MANA
            : unit == ResourceUnit.IRONS_MANA ? ResourceUnit.ARS_MANA : null;
    }
}