package dev.kizuna.meridian.healing;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.protocol.pb.BodyMessages.HealthTarget;
import dev.kizuna.meridian.protocol.pb.HealthMessages.DeathProtection;
import dev.kizuna.meridian.protocol.pb.HealthMessages.HealBody;
import dev.kizuna.meridian.protocol.pb.HealthMessages.Healing;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;

/** 平均治疗与图腾下限只生成意图，实际 HP 由框架事务写入。 */
public final class HealingRules {
    private HealingRules() {
        // 所有计算依据本次权威快照，无模板或人体 ID 兜底。
    }

    public static HealBody distribute(BodySnapshot body, double totalHp) {
        // 先收集仍有 HP 的缺血部位；零 HP 视为损毁，普通回血不能使其恢复。
        if (!Double.isFinite(totalHp) || totalHp < 0) {
            throw HealingErrors.invalid(HealingErrors.HOST);
        }
        var result = HealBody.newBuilder().setSourceId("meridian_vanilla:healing");
        if (body.getVitality().getDead()) {
            return result.build();
        }
        var deficits = new ArrayList<Deficit>();
        for (var part : body.getStructure().getPartsList()) {
            var state = body.getPartStatesList().stream()
                    .filter(candidate -> candidate.getId().equals(part.getId())).findFirst().orElseThrow();
            if (state.getHp() > 0 && state.getHp() < part.getMaxHp()) {
                deficits.add(new Deficit(part.getId(), part.getMaxHp() - state.getHp()));
            }
        }

        // 从缺口最小者开始封顶，剩余总量均分给后续部位，溢出不会被浪费。
        deficits.sort(Comparator.comparingDouble(Deficit::missingHp));
        double remainingHp = totalHp;
        int remainingParts = deficits.size();
        for (Deficit deficit : deficits) {
            double dose = Math.min(deficit.missingHp(), remainingHp / remainingParts);
            if (dose > 0) {
                result.addDoses(Healing.newBuilder().setTarget(
                        HealthTarget.newBuilder().setPartId(deficit.partId())).setHp(dose));
                remainingHp = Math.max(0, remainingHp - dose);
            }
            remainingParts--;
        }
        return result.build();
    }

    /**
     * 自然回血按部位加权：先照 {@link #distribute} 均分，再把每一处分到的那一份乘这一处的倍数，封顶到这一处的缺口。
     * 没写倍数的部位照旧；倍数 0 表示这一处这次不回。倍数由外治附属给（包扎加快、接骨中停回），只用于自然回血。
     */
    public static HealBody weigh(BodySnapshot body, HealBody even, Map<String, Double> multipliers) {
        // 倍数必须是有限非负数；读不出缺口的目标（不是部位）原样保留。
        var result = HealBody.newBuilder().setSourceId(even.getSourceId());
        for (Healing dose : even.getDosesList()) {
            String partId = dose.getTarget().getPartId();
            double multiplier = multipliers.getOrDefault(partId, 1.0);
            if (!Double.isFinite(multiplier) || multiplier < 0) {
                throw HealingErrors.invalid(HealingErrors.HOST);
            }
            double weighed = Math.min(dose.getHp() * multiplier, missingHp(body, partId));
            if (weighed > 0) {
                result.addDoses(dose.toBuilder().setHp(weighed));
            }
        }
        return result.build();
    }

    private static double missingHp(BodySnapshot body, String partId) {
        // 这一处的上限减当前 HP；均分时已确认它在构型里。
        double maximum = body.getStructure().getPartsList().stream()
                .filter(part -> part.getId().equals(partId)).findFirst().orElseThrow().getMaxHp();
        double hp = body.getPartStatesList().stream()
                .filter(part -> part.getId().equals(partId)).findFirst().orElseThrow().getHp();
        return Math.max(0, maximum - hp);
    }

    public static DeathProtection totemProtection(BodySnapshot body, double ratio) {
        // 图腾属于保命例外；所有 HP 账户在同一伤害事务内达到下限，不清除已有伤势。
        var protection = DeathProtection.newBuilder().setSourceId("meridian_vanilla:totem");
        for (var part : body.getStructure().getPartsList()) {
            protection.addMinimumHp(Healing.newBuilder().setTarget(HealthTarget.newBuilder().setPartId(part.getId()))
                    .setHp(part.getMaxHp() * ratio));
        }
        for (var tissue : body.getStructure().getTissuesList()) {
            protection.addMinimumHp(Healing.newBuilder().setTarget(HealthTarget.newBuilder().setTissueId(tissue.getId()))
                    .setHp(tissue.getMaxHp() * ratio));
        }
        for (var organ : body.getStructure().getOrgansList()) {
            protection.addMinimumHp(Healing.newBuilder().setTarget(HealthTarget.newBuilder().setOrganId(organ.getId()))
                    .setHp(organ.getMaxHp() * ratio));
        }
        return protection.build();
    }

    public static double partHp(BodySnapshot body) {
        // 组织、器官有独立 HP，不重复计入原版血条的身体总账。
        return body.getPartStatesList().stream().mapToDouble(part -> part.getHp()).sum();
    }

    public static double partMaximum(BodySnapshot body) {
        // 映射使用实例实际上限，兼容永久改造与临时生命提升。
        return body.getStructure().getPartsList().stream().mapToDouble(part -> part.getMaxHp()).sum();
    }

    private record Deficit(String partId, double missingHp) { }
}
