package com.otectus.arsnspells.util;

import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.otectus.arsnspells.affinity.AffinityBonuses;
import com.otectus.arsnspells.augmentation.ResonanceManager;
import com.otectus.arsnspells.config.AnsConfig;
import com.otectus.arsnspells.config.MultiSchoolPowerPolicy;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Iron's Spellbooks-aware spell scaling for Ars Nouveau spells. The {@code ELEMENT_MAP}
 * resolves Iron's {@code AttributeRegistry} entries, so this class must never be loaded
 * on a server that does not have Iron's installed. All callers are expected to gate
 * on {@link com.otectus.arsnspells.compat.IronsCompat#isLoaded()} first; the map itself
 * is lazily built so that even a stray accidental import will not trip a static initializer
 * crash before the gate runs.
 *
 * <p>Forge 1.20.1 note: Iron's {@code AttributeRegistry} entries are
 * {@code RegistryObject<Attribute>}s, unwrapped with {@code .get()}; the NeoForge 1.21.1 build
 * passes the equivalent holders directly. The arithmetic is identical.
 *
 * <h2>Which school scales a multi-school spell</h2>
 * Damage scaling aggregates over <em>every</em> school {@link SpellAnalysis.Result#schools()}
 * resolved, under the configured {@code multi_school_power_policy}
 * ({@link MultiSchoolPowerPolicy}); affinity and progression credit the primary
 * ({@link SpellAnalysis.Result#dominantSchool()}) school only. That split is deliberate: a
 * dual-element spell should be able to scale with either of the caster's elemental powers, but
 * it must still train exactly one affinity track. No policy sums the matching bonuses, so a
 * spell never gets stronger merely for carrying more school labels.
 */
public class SpellScalingUtil {
    private static volatile Map<String, RegistryObject<Attribute>> ELEMENT_MAP;

    private static Map<String, RegistryObject<Attribute>> elementMap() {
        Map<String, RegistryObject<Attribute>> m = ELEMENT_MAP;
        if (m == null) {
            synchronized (SpellScalingUtil.class) {
                m = ELEMENT_MAP;
                if (m == null) {
                    m = new HashMap<>();
                    m.put("fire", AttributeRegistry.FIRE_SPELL_POWER);
                    m.put("ice", AttributeRegistry.ICE_SPELL_POWER);
                    m.put("lightning", AttributeRegistry.LIGHTNING_SPELL_POWER);
                    m.put("holy", AttributeRegistry.HOLY_SPELL_POWER);
                    m.put("ender", AttributeRegistry.ENDER_SPELL_POWER);
                    m.put("blood", AttributeRegistry.BLOOD_SPELL_POWER);
                    m.put("evocation", AttributeRegistry.EVOCATION_SPELL_POWER);
                    m.put("nature", AttributeRegistry.NATURE_SPELL_POWER);
                    m.put("eldritch", AttributeRegistry.ELDRITCH_SPELL_POWER);
                    ELEMENT_MAP = m;
                }
            }
        }
        return m;
    }

    /**
     * The scaling factors that produced one multiplier, kept together so callers and the
     * later diagnostics work can explain a number instead of just reporting it.
     *
     * @param matchedSchool the Ars school {@link SpellAnalysis} resolved, or {@code null}
     *                      when no school matched and only generic power applied
     * @param schoolPower   the matching elemental attribute value, or {@code 1.0} when
     *                      {@code matchedSchool} is null (so its additive term is zero)
     * @param uncapped      the product before {@code spell_power_cap} was applied
     */
    public record SpellPowerBreakdown(float globalPower, String matchedSchool, float schoolPower,
                                      float affinity, float resonance, float uncapped,
                                      float multiplier) {}

    /**
     * The school that ended up scaling a spell and the attribute value it contributed.
     *
     * @param matchedSchool the school whose Iron's attribute was used, {@code null} when none
     *                      matched; for {@link MultiSchoolPowerPolicy#AVERAGE} the matched
     *                      schools joined with {@code +}, since no single one won
     * @param schoolPower   the aggregated attribute value, or {@code 1.0} when nothing matched
     *                      (so its additive term in {@link #combine} is zero)
     */
    public record SchoolAggregate(String matchedSchool, float schoolPower) {}

    /**
     * Reduce the caster's matching elemental attribute values to the one value that scales the
     * spell, under {@code policy}.
     *
     * <p>Pure: {@code values} is an already-collected, insertion-ordered map of school id →
     * attribute value, containing only schools that have an Iron's counterpart. Kept free of
     * {@link Player} and of config reads so the policy can be unit-tested directly - the
     * failure mode it guards against (an all-element spell collecting four bonuses at once) is
     * pure arithmetic and deserves a test that does not need a Minecraft bootstrap.
     *
     * <p>No policy adds the values together; see {@link MultiSchoolPowerPolicy}. An empty map
     * yields {@code (null, 1.0f)}, the same neutral result as a spell whose school Iron's has no
     * attribute for.
     *
     * @param primarySchool the spell's dominant school, the only one {@code PRIMARY} considers
     */
    public static SchoolAggregate aggregateSchoolPower(MultiSchoolPowerPolicy policy,
                                                       Map<String, Float> values,
                                                       String primarySchool) {
        if (values == null || values.isEmpty()) {
            return new SchoolAggregate(null, 1.0f);
        }

        if (policy == MultiSchoolPowerPolicy.PRIMARY) {
            // A primary school with no Iron's counterpart contributes nothing, even when a
            // secondary school of the same spell does have one.
            Float value = values.get(primarySchool);
            return value == null ? new SchoolAggregate(null, 1.0f)
                                 : new SchoolAggregate(primarySchool, value);
        }

        if (policy == MultiSchoolPowerPolicy.AVERAGE) {
            float total = 0.0f;
            StringBuilder matched = new StringBuilder();
            for (Map.Entry<String, Float> entry : values.entrySet()) {
                total += entry.getValue();
                if (matched.length() > 0) {
                    matched.append('+');
                }
                matched.append(entry.getKey());
            }
            return new SchoolAggregate(matched.toString(), total / values.size());
        }

        // MAX (the default, and the fallback for any policy added without a branch here).
        // Ties keep the earliest-resolved school so the reported answer is deterministic.
        String bestSchool = null;
        float best = Float.NEGATIVE_INFINITY;
        for (Map.Entry<String, Float> entry : values.entrySet()) {
            if (entry.getValue() > best) {
                best = entry.getValue();
                bestSchool = entry.getKey();
            }
        }
        return new SchoolAggregate(bestSchool, best);
    }

    /**
     * The scaling formula itself, with every input already resolved.
     *
     * <p>Split out of {@link #getMultiplierForCaster} so it can be unit-tested without a
     * {@link Player} or a Minecraft bootstrap: it touches neither registry nor config. The
     * arithmetic is unchanged - additive school stacking, then multiplicative affinity and
     * resonance, then the cap.
     *
     * <p>Pass {@code schoolPower = 1.0f} when no school matched; the additive term is
     * {@code schoolPower - 1.0f}, so that contributes nothing.
     */
    public static float combine(float globalPower, float schoolPower, float affinity,
                                float resonance, float cap) {
        // ANS-33: sanitize non-finite inputs so NaN/Infinity never bypass Math.min(value, cap).
        if (!Float.isFinite(globalPower) || !Float.isFinite(schoolPower)
                || !Float.isFinite(affinity) || !Float.isFinite(resonance)
                || !Float.isFinite(cap)) {
            return 1.0f;
        }
        if (cap <= 0.0f) {
            return 0.0f;
        }
        double value = ((double) globalPower + ((double) schoolPower - 1.0)) * (double) affinity * (double) resonance;
        if (Double.isNaN(value)) {
            return 1.0f;
        }
        if (value <= 0.0) {
            return 0.0f;
        }
        if (value >= (double) cap) {
            return cap;
        }
        float narrowed = (float) value;
        return Float.isFinite(narrowed) ? Math.max(0.0f, Math.min(narrowed, cap)) : cap;
    }

    /**
     * ANS-33: compute scaled Ars damage safely. Leaves non-finite or {@code <= 0} upstream hits
     * untouched, skips invalid/non-finite multipliers or float overflow, and applies a nonnegative
     * floor for legitimate negative modifiers.
     */
    public static java.util.Optional<Float> computeScaledArsDamage(float rawDamage, float multiplier) {
        if (!Float.isFinite(rawDamage) || rawDamage <= 0.0f || !Float.isFinite(multiplier)) {
            return java.util.Optional.empty();
        }
        double scaled = (double) rawDamage * (double) multiplier;
        if (!Double.isFinite(scaled)) {
            return java.util.Optional.empty();
        }
        float result = (float) Math.max(0.0, scaled);
        return Float.isFinite(result) ? java.util.Optional.of(result) : java.util.Optional.empty();
    }

    /**
     * ANS-33: compute Iron's damage with flat Ars perk bonus safely. Preserves zeroed, negative,
     * or non-finite upstream hits untouched, skips non-finite bonuses or float overflow, and
     * applies a nonnegative floor for legitimate negative modifiers.
     */
    public static java.util.Optional<Float> computeScaledIronsDamage(float nativeAmount, double flatBonus) {
        if (!Float.isFinite(nativeAmount) || nativeAmount <= 0.0f
                || !Double.isFinite(flatBonus) || flatBonus == 0.0) {
            return java.util.Optional.empty();
        }
        double sum = (double) nativeAmount + flatBonus;
        if (!Double.isFinite(sum)) {
            return java.util.Optional.empty();
        }
        float result = (float) Math.max(0.0, sum);
        return Float.isFinite(result) ? java.util.Optional.of(result) : java.util.Optional.empty();
    }

    /**
     * Resolve the full spell-power multiplier for {@code player} casting {@code spell}, along
     * with the factors that produced it.
     *
     * <p>Reads Iron's {@code SPELL_POWER} and the elemental attributes for the spell's schools,
     * so it inherits this class's Iron's-only contract: callers must be behind the Iron's-loaded
     * gate.
     */
    public static SpellPowerBreakdown getMultiplierForCaster(Player player, Spell spell) {
        return getMultiplierForCaster(player, spell, null);
    }

    /**
     * {@link #getMultiplierForCaster(Player, Spell)} for a spell as cast in {@code context}.
     *
     * <p>When the cast carries an explicit school (see
     * {@link com.otectus.arsnspells.spell.SpellSchoolChoice}), that one school is the only
     * candidate: its power attribute and its affinity track scale the spell, and the glyphs'
     * own schools contribute nothing, under every {@code multi_school_power_policy}. A cast
     * without one scales exactly as before.
     */
    public static SpellPowerBreakdown getMultiplierForCaster(Player player, Spell spell,
                                                             @javax.annotation.Nullable
                                                             com.hollingsworth.arsnouveau.api.spell.SpellContext context) {
        double rawGlobal = player.getAttributeValue(AttributeRegistry.SPELL_POWER.get());
        if (!Double.isFinite(rawGlobal) || !Float.isFinite((float) rawGlobal)) {
            return new SpellPowerBreakdown(1.0f, null, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f);
        }
        float globalPower = (float) rawGlobal;

        SpellAnalysis.Result analysis = SpellAnalysis.analyze(spell, context);
        String school = analysis.schoolKey();

        MultiSchoolPowerPolicy policy =
            MultiSchoolPowerPolicy.fromString(AnsConfig.MULTI_SCHOOL_POWER_POLICY.get());
        Map<String, Float> schoolPowers = new LinkedHashMap<>();
        boolean invalidSchoolContribution = false;
        for (String candidate : analysis.allSchoolKeys()) {
            java.util.OptionalDouble publicPower =
                com.otectus.arsnspells.compat.IronsSchoolAttributes.powerFor(candidate, player);
            if (publicPower.isPresent()) {
                double rawSchool = publicPower.getAsDouble();
                if (!Double.isFinite(rawSchool) || !Float.isFinite((float) rawSchool)) {
                    invalidSchoolContribution = true;
                    break;
                }
                schoolPowers.put(candidate, (float) rawSchool);
            }
        }
        if (invalidSchoolContribution) {
            return new SpellPowerBreakdown(globalPower, school, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f);
        }
        SchoolAggregate aggregate = aggregateSchoolPower(policy, schoolPowers, school);
        String matchedSchool = aggregate.matchedSchool();
        float schoolPower = aggregate.schoolPower();

        float affinity = 1.0f;
        if (AnsConfig.ENABLE_AFFINITY_SYSTEM.get()) {
            String affinityKey = com.otectus.arsnspells.compat.IronsSchoolAttributes.hasRegisteredSchool(school) ? school : null;
            if (affinityKey != null) {
                affinity = AffinityBonuses.getAttributeMultiplier(player, affinityKey);
            }
        }

        float resonance = 1.0f;
        if (AnsConfig.flag(AnsConfig.ENABLE_RESONANCE_SYSTEM, false)
            && AnsConfig.flag(AnsConfig.ENABLE_ARS_RESONANCE, true)) {
            double rawRes = ResonanceManager.getResonance(player);
            if (!Double.isFinite(rawRes) || !Float.isFinite((float) rawRes)) {
                return new SpellPowerBreakdown(globalPower, matchedSchool, schoolPower, 1.0f, 1.0f, 1.0f, 1.0f);
            }
            resonance = (float) rawRes;
        }

        double rawCap = AnsConfig.SPELL_POWER_CAP.get();
        if (!Double.isFinite(rawCap) || !Float.isFinite((float) rawCap) || !Float.isFinite(affinity)) {
            return new SpellPowerBreakdown(globalPower, matchedSchool, schoolPower, 1.0f, resonance, 1.0f, 1.0f);
        }
        float cap = (float) rawCap;
        double uncappedDouble = ((double) globalPower + ((double) schoolPower - 1.0)) * (double) affinity * (double) resonance;
        float uncapped = Double.isFinite(uncappedDouble) && Float.isFinite((float) uncappedDouble)
            ? (float) uncappedDouble
            : combine(globalPower, schoolPower, affinity, resonance, cap);
        float multiplier = combine(globalPower, schoolPower, affinity, resonance, cap);
        return new SpellPowerBreakdown(globalPower, matchedSchool, schoolPower, affinity,
                                       resonance, uncapped, multiplier);
    }
}
