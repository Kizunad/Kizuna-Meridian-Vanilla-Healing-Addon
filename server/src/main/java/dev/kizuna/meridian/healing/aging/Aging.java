package dev.kizuna.meridian.healing.aging;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.VitalityState;

/** 从身体的寿元算衰老档位：已用寿元（年龄加额外支出）占寿命上限的比例，过了第几道门槛就是第几档。 */
public final class Aging {
    public static final int NONE = 0;

    private Aging() {
        // 只有静态规则。
    }

    /** 已用寿元占上限的比例；没有寿命上限的身体算 0。 */
    public static double usedRatio(VitalityState vitality) {
        double limit = vitality.getLifespanLimitSeconds();
        if (!(limit > 0)) {
            return 0;
        }
        return (vitality.getAgeSeconds() + vitality.getSpentLifespanSeconds()) / limit;
    }

    /** 0 是不衰老，1 到 3 是衰老 Ⅰ 到 Ⅲ。关掉了、或人已经死了，都是 0。 */
    public static int tier(BodySnapshot body, AgingConfig config) {
        if (!config.enabled() || body.getVitality().getDead()) {
            return NONE;
        }
        double used = usedRatio(body.getVitality());
        int tier = NONE;
        for (int index = 0; index < AgingConfig.TIERS; index++) {
            if (used >= config.thresholds().get(index)) {
                tier = index + 1;
            }
        }
        return tier;
    }
}
