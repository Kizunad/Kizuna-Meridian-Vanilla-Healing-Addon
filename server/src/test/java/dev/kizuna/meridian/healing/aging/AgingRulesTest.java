package dev.kizuna.meridian.healing.aging;

import dev.kizuna.meridian.healing.HealingConfig;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.VitalityState;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 衰老规则：已用寿元比例判档、读 [aging] 配置。 */
public class AgingRulesTest {
    private static final AgingConfig CONFIG = HealingConfig.parse("").aging();
    private static final double LIMIT = 1000;
    private static final double TOLERANCE = 1e-12;

    @Test
    public void bundledConfigHasThreeTiersAtEightyNinetyAndNinetyFive() {
        assertEquals(List.of(0.80, 0.90, 0.95), CONFIG.thresholds());
        assertEquals(List.of(0.85, 0.70, 0.55), CONFIG.heal());
        assertEquals(1, CONFIG.healMultiplier(0), TOLERANCE);
        assertEquals(0.55, CONFIG.healMultiplier(3), TOLERANCE);
    }

    @Test
    public void tierCountsAgeAndExtraSpendingAgainstTheLimit() {
        // 门槛本身算进这一档；年龄和额外支出加在一起算。
        assertEquals(Aging.NONE, Aging.tier(body(790, 0, false), CONFIG));
        assertEquals(1, Aging.tier(body(800, 0, false), CONFIG));
        assertEquals(1, Aging.tier(body(700, 110, false), CONFIG));
        assertEquals(2, Aging.tier(body(900, 0, false), CONFIG));
        assertEquals(3, Aging.tier(body(940, 10, false), CONFIG));
        assertEquals(3, Aging.tier(body(999, 0, false), CONFIG));
    }

    @Test
    public void deadOrDisabledOrLimitlessMeansNoAging() {
        assertEquals(Aging.NONE, Aging.tier(body(960, 0, true), CONFIG));
        var off = HealingConfig.parse("[aging]\nenabled = false\n").aging();
        assertEquals(Aging.NONE, Aging.tier(body(960, 0, false), off));
        var limitless = BodySnapshot.newBuilder().setVitality(VitalityState.newBuilder().setAgeSeconds(5)).build();
        assertEquals(Aging.NONE, Aging.tier(limitless, CONFIG));
    }

    @Test
    public void oldConfigWithoutTheSectionOrMissingKeysFallsBackToBundled() {
        assertEquals(CONFIG, HealingConfig.parse("hp_per_vanilla_hp = 1.0\n").aging());
        var partial = HealingConfig.parse("[aging]\nheal = [0.9, 0.8, 0.7]\n").aging();
        assertEquals(CONFIG.thresholds(), partial.thresholds());
        assertEquals(List.of(0.9, 0.8, 0.7), partial.heal());
    }

    @Test
    public void badValuesAreRejected() {
        // 拼错的键、档数不对、门槛不递增或越界、倍数比上一档还高或不在 (0, 1]，都拒绝启动。
        for (String bad : List.of("[aging]\ntypo = 1\n", "[aging]\nthresholds = [0.8, 0.9]\n",
                "[aging]\nthresholds = [0.9, 0.8, 0.95]\n", "[aging]\nthresholds = [0.8, 0.9, 1.0]\n",
                "[aging]\nheal = [0.7, 0.8, 0.5]\n", "[aging]\nheal = [0.0, 0.0, 0.0]\n",
                "[aging]\nheal = [1.2, 0.8, 0.5]\n", "aging = 3\n")) {
            assertThrows(bad, IllegalArgumentException.class, () -> HealingConfig.parse(bad));
        }
    }

    private static BodySnapshot body(double age, double spent, boolean dead) {
        return BodySnapshot.newBuilder().setVitality(VitalityState.newBuilder().setAgeSeconds(age)
                .setLifespanLimitSeconds(LIMIT).setSpentLifespanSeconds(spent).setDead(dead)).build();
    }
}
