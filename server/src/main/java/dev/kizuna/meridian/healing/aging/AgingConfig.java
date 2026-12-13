package dev.kizuna.meridian.healing.aging;

import dev.kizuna.meridian.healing.HealingErrors;
import org.tomlj.TomlArray;
import org.tomlj.TomlTable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 衰老配置（meridian-vanilla-healing.toml 的 [aging] 一节）：寿元用到几成起挂哪一档、每档伤势恢复打几折。
 * 三档从低到高排；门槛递增、都在 (0, 1) 里，倍数在 (0, 1] 里且一档比一档低或持平。
 */
public record AgingConfig(boolean enabled, List<Double> thresholds, List<Double> heal) {
    public static final int TIERS = 3;
    private static final Set<String> KEYS = Set.of("enabled", "thresholds", "heal");

    public AgingConfig {
        thresholds = List.copyOf(thresholds);
        heal = List.copyOf(heal);
        if (thresholds.size() != TIERS || heal.size() != TIERS) {
            throw HealingErrors.invalid(HealingErrors.CONFIG);
        }
        double previousThreshold = 0;
        double previousHeal = 1;
        for (int tier = 0; tier < TIERS; tier++) {
            double threshold = thresholds.get(tier);
            double multiplier = heal.get(tier);
            if (!(threshold > previousThreshold && threshold < 1) || !(multiplier > 0 && multiplier <= previousHeal)) {
                throw HealingErrors.invalid(HealingErrors.CONFIG);
            }
            previousThreshold = threshold;
            previousHeal = multiplier;
        }
    }

    /** 这一档（1 到 3）的伤势恢复倍数；0 档是 1。 */
    public double healMultiplier(int tier) {
        return tier == 0 ? 1 : heal.get(tier - 1);
    }

    /**
     * 读 [aging] 一节。这一节是后加的：整节没有、或少了键，都按随包初值（fallback）算；
     * 拼错的键、类型不对、越界的值一律拒绝。
     */
    public static AgingConfig parse(TomlTable table, TomlTable fallback) {
        if (fallback == null) {
            throw HealingErrors.invalid(HealingErrors.CONFIG);
        }
        TomlTable aging = table == null ? fallback : table;
        if (!KEYS.containsAll(aging.keySet())) {
            throw HealingErrors.invalid(HealingErrors.CONFIG);
        }
        return new AgingConfig(aging.getBoolean("enabled", () -> fallback.getBoolean("enabled")),
                numbers(aging, fallback, "thresholds"), numbers(aging, fallback, "heal"));
    }

    private static List<Double> numbers(TomlTable table, TomlTable fallback, String key) {
        TomlArray array = table.contains(key) ? table.getArray(key) : fallback.getArray(key);
        List<Double> numbers = new ArrayList<>();
        for (int index = 0; index < array.size(); index++) {
            // 整数（如 1）也收，按小数算。
            if (!(array.get(index) instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                throw HealingErrors.invalid(HealingErrors.CONFIG);
            }
            numbers.add(number.doubleValue());
        }
        return numbers;
    }
}
