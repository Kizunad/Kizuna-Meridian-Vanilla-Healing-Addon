package dev.kizuna.meridian.healing.fabric;

import dev.kizuna.meridian.healing.HealingErrors;
import dev.kizuna.meridian.healing.injury.Injuries;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 外治附属（包扎、夹板一类）接到原版治疗上的口子：给某个部位的自然回血乘倍数，给某个部位的伤势档设下限。
 * 状态归外治附属自己存，这里每次自然回血、每次算伤势时现问；只在服务端主线程调用。
 */
public final class HealingTreatments {
    private static final List<Treatment> TREATMENTS = new CopyOnWriteArrayList<>();

    private HealingTreatments() {
        // 只有静态登记。
    }

    /** 一个外治附属登记一次；初始化期调用。 */
    public static void register(Treatment treatment) {
        TREATMENTS.add(treatment);
    }

    /** 外治附属对一具身体此刻的看法。 */
    public interface Treatment {
        /** 每个部位的自然回血倍数：1 照旧，大于 1 加快，0 这一处不自然回血。没写的部位照旧。 */
        Map<String, Double> naturalMultipliers(LivingEntity entity, BodySnapshot body);

        /** 每个部位至少按哪一档伤势算，只收 {@link Injuries#NONE} 或 {@link Injuries#INJURED}。没写的部位照 HP 算。 */
        Map<String, Integer> tierFloors(LivingEntity entity, BodySnapshot body);
    }

    /**
     * 这一处此刻是不是被外治停了自愈（例如夹板接骨中）：有一家给了倍数 0 就算。
     * 自然回血以外的自愈（Human 睡醒那一笔）用它决定跳不跳过这一处；包扎的加快倍数不乘到那一笔上。
     */
    public static boolean suspended(LivingEntity entity, BodySnapshot body, String partId) {
        return naturalMultipliers(entity, body).getOrDefault(partId, 1.0) == 0;
    }

    static Map<String, Double> naturalMultipliers(LivingEntity entity, BodySnapshot body) {
        // 几家都给了同一处时连乘；一般只有医疗附属一家。
        Map<String, Double> combined = new HashMap<>();
        for (Treatment treatment : TREATMENTS) {
            treatment.naturalMultipliers(entity, body).forEach((partId, multiplier) -> {
                if (!Double.isFinite(multiplier) || multiplier < 0) {
                    throw HealingErrors.invalid(HealingErrors.HOST);
                }
                combined.merge(partId, multiplier, (left, right) -> left * right);
            });
        }
        return combined;
    }

    static Map<String, Integer> tierFloors(LivingEntity entity, BodySnapshot body) {
        // 几家都给了同一处时取重的那档；下限不能直接给「归零」，归零只能由 HP 算出来。
        Map<String, Integer> combined = new HashMap<>();
        for (Treatment treatment : TREATMENTS) {
            treatment.tierFloors(entity, body).forEach((partId, floor) -> {
                if (floor < Injuries.NONE || floor > Injuries.INJURED) {
                    throw HealingErrors.invalid(HealingErrors.HOST);
                }
                combined.merge(partId, floor, Math::max);
            });
        }
        return combined;
    }
}
