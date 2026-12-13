package dev.kizuna.meridian.healing.test;

import dev.kizuna.meridian.healing.fabric.AgingEffect;
import dev.kizuna.meridian.healing.fabric.HealingFabric;
import dev.kizuna.meridian.healing.fabric.InjuryFabric;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 衰老：寿元用到八成、九成、九成五分别挂衰老 Ⅰ、Ⅱ、Ⅲ，跟着身体走。身体是测试宿主按给定寿元搭的样例身体
 * （寿命上限 1000 生物秒，测试宿主不推进年龄），生物和玩家走同一条同步路。
 */
public final class AgingGameTest {
    private static final int TIMEOUT = 200;
    /** 身体同步后效果在下一个实体 tick 落到实体上，留两 tick。 */
    private static final int SETTLE_TICKS = 2;
    /** 效果被人单独清掉后，最迟下一次每秒同步时挂回来。 */
    private static final int RESYNC_TICKS = 25;
    private static final double HALF_HP = 50;
    private static final double HEAL_VANILLA_HP = 10;
    private static final double TOLERANCE = 1e-9;
    private static final double BELOW_FIRST = 0.79;
    private static final double FIRST = 0.81;
    private static final double SECOND = 0.91;
    private static final double THIRD = 0.96;

    @GameTest(maxTicks = TIMEOUT)
    public void tierFollowsLifespanUsedOnCreatures(GameTestHelper context) {
        // 79% 不挂；81%、91%、96% 依次是 Ⅰ、Ⅱ、Ⅲ。生物（这里是牛）和玩家一样。
        LivingEntity young = aged(context, 1, BELOW_FIRST);
        LivingEntity first = aged(context, 2, FIRST);
        LivingEntity second = aged(context, 3, SECOND);
        LivingEntity third = aged(context, 4, THIRD);
        context.runAfterDelay(SETTLE_TICKS, () -> {
            context.assertTrue(!young.hasEffect(AgingEffect.holder()), "寿元用到七成九不该衰老");
            level(context, first, 0);
            level(context, second, 1);
            level(context, third, 2);
            MobEffectInstance shown = first.getEffect(AgingEffect.holder());
            context.assertTrue(shown.isInfiniteDuration() && shown.isAmbient() && shown.isVisible()
                    && shown.showIcon(), "衰老是不限时、带淡粒子、显示图标的常驻效果");
            context.succeed();
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void playerAgesMilkCannotClearItAndASingledOutClearComesBack(GameTestHelper context) {
        // 玩家寿元用到九成一：衰老 Ⅱ。喝牛奶清不掉；点名清掉的一秒多以后又挂回来。
        ServerPlayer player = TestPlayers.detached(context.getLevel(), "aging_player");
        HealingGameTest.bindAged(player, HALF_HP, SECOND);
        // 不在世界里的测试玩家自己不 tick：这里替它走一遍实体 tick；「一秒后挂回来」用每秒刷新那条路走一遍。
        InjuryFabric.tick(player);
        context.runAfterDelay(SETTLE_TICKS, () -> {
            level(context, player, 1);
            player.addEffect(new MobEffectInstance(MobEffects.SPEED, TIMEOUT));
            new ItemStack(Items.MILK_BUCKET).finishUsingItem(player.level(), player);
            context.assertTrue(!player.hasEffect(MobEffects.SPEED), "牛奶没有清掉速度");
            level(context, player, 1);
            context.assertTrue(player.removeEffect(AgingEffect.holder()), "点名清除失败");
            context.runAfterDelay(RESYNC_TICKS, () -> {
                HealingFabric.refresh(player);
                InjuryFabric.tick(player);
                level(context, player, 1);
                player.discard();
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void droppingBelowTheFirstThresholdLiftsIt(GameTestHelper context) {
        // 身体同步到一份寿元用了七成九的（比如用了延寿的东西）：下一 tick 撤掉。
        LivingEntity cow = aged(context, 1, FIRST);
        context.runAfterDelay(SETTLE_TICKS, () -> {
            level(context, cow, 0);
            BodySnapshot body = HealingFabric.inspect(cow).orElseThrow().body();
            var vitality = body.getVitality().toBuilder()
                    .setAgeSeconds(BELOW_FIRST * HealingGameTest.LIFESPAN_SECONDS);
            HealingFabric.sync(cow, body.toBuilder().setVitality(vitality).build());
            context.runAfterDelay(SETTLE_TICKS, () -> {
                context.assertTrue(!cow.hasEffect(AgingEffect.holder()), "寿元降回门槛以下没有撤掉衰老");
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void woundsHealSlowerTierByTier(GameTestHelper context) {
        // 同样一次回血 10：不衰老的回满 10，Ⅰ、Ⅱ、Ⅲ 依次只回配置里的 0.85、0.70、0.55 倍。
        LivingEntity young = aged(context, 1, BELOW_FIRST);
        LivingEntity first = aged(context, 2, FIRST);
        LivingEntity second = aged(context, 3, SECOND);
        LivingEntity third = aged(context, 4, THIRD);
        context.runAfterDelay(SETTLE_TICKS, () -> {
            var aging = HealingFabric.config().aging();
            healed(context, young, 1);
            healed(context, first, aging.healMultiplier(1));
            healed(context, second, aging.healMultiplier(2));
            healed(context, third, aging.healMultiplier(3));
            context.succeed();
        });
    }

    private static LivingEntity aged(GameTestHelper context, int x, double usedRatio) {
        LivingEntity cow = context.spawn(EntityTypes.COW, x, 2, 1);
        HealingGameTest.bindAged(cow, HALF_HP, usedRatio);
        return cow;
    }

    private static void level(GameTestHelper context, LivingEntity entity, int amplifier) {
        MobEffectInstance effect = entity.getEffect(AgingEffect.holder());
        context.assertTrue(effect != null && effect.getAmplifier() == amplifier,
                "衰老等级不对：要 " + amplifier + "，实际 " + (effect == null ? "没有" : effect.getAmplifier()));
    }

    private static void healed(GameTestHelper context, LivingEntity entity, double multiplier) {
        double healed = HealingFabric.heal(entity, HealingFabric.inspect(entity).orElseThrow(), HEAL_VANILLA_HP);
        double expected = HEAL_VANILLA_HP * multiplier;
        context.assertTrue(Math.abs(healed - expected) < TOLERANCE,
                "回血量不对：要 " + expected + "，实际 " + healed);
    }
}
