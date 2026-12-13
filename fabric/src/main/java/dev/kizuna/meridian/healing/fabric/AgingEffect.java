package dev.kizuna.meridian.healing.fabric;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/**
 * 衰老状态效果（Ⅰ、Ⅱ、Ⅲ）：寿元用到配置的几成就挂，跟着身体走，不存倒计时。本身不带属性修正；
 * 伤势恢复变慢经 {@link HealingFabric#registerHealScale} 按身上这一档算。两端都注册，客户端才认得图标。
 */
public final class AgingEffect {
    /** 灰白偏暖，和原版、伤势的效果颜色都不撞。 */
    private static final int COLOR = 0xC9C2B4;
    private static Holder<MobEffect> holder;

    private AgingEffect() {
        // 只在模组初始化时注册一次。
    }

    static void register() {
        holder = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
                Identifier.fromNamespaceAndPath(InjuryEffects.MOD_ID, "aging"), new Sign());
        HealingFabric.registerHealScale(AgingEffect::healScale);
    }

    public static Holder<MobEffect> holder() {
        return holder;
    }

    /** 身上衰老这一档（1 到 3）；没有衰老是 0。按伤势记录里最近一次同步算出的档位，不看效果栏。 */
    public static int tier(LivingEntity entity) {
        return ((InjuryEntityAccess) entity).meridian$injuries().agingTier;
    }

    private static double healScale(LivingEntity entity) {
        return HealingFabric.config().aging().healMultiplier(tier(entity));
    }

    private static final class Sign extends MobEffect {
        private Sign() {
            // 有害类；颜色用在淡淡的环境粒子上。
            super(MobEffectCategory.HARMFUL, COLOR);
        }
    }
}
