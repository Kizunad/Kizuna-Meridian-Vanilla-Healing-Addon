package dev.kizuna.meridian.healing.test;

import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.ShowTradesToPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 主手废了的生物，原版那些「凭空变一件东西放进主手再用」的动作不再发生，地上不会多出东西：
 * 流浪商人夜里喝隐身药水、女巫喝药、村民亮出交易货物。每一条都配一只手好的作对照，证明这个动作在测试里确实会发生。
 * 另有一条：掉落率为 0 的东西手废时不掉，留在手里但用不了。
 */
public final class CrippledHandConjureGameTest {
    private static final String NIGHT = "meridian_healing_test:night";
    private static final int TIMEOUT = 400;
    /** 出生后等类人附属绑好人体。 */
    private static final int BIRTH_TICKS = 5;
    /** 打完手等身体同步、伤势挂上。 */
    private static final int SETTLE_TICKS = 2;
    /** 掉过一次以后再看一阵：断手每刻都在查，这么久里再有东西进手就会再掉。 */
    private static final int RECHECK_TICKS = 100;
    /** 商人喝一瓶药 32 tick；给足几轮，手废的那只照原来的毛病早该掉好几瓶了。 */
    private static final int TRADER_WATCH_TICKS = 300;
    /** 着火的女巫每 tick 有 15% 起意喝防火药，一瓶 32 tick。 */
    private static final int WITCH_WATCH_TICKS = 160;
    private static final double RIGHT_HAND_HP = 8;
    private static final double LEFT_HAND_HP = 8;
    private static final double LOOK_AROUND = 16;
    private static final BlockPos LEFT_SPOT = new BlockPos(1, 2, 1);
    private static final BlockPos RIGHT_SPOT = new BlockPos(5, 2, 5);

    @GameTest(environment = NIGHT, maxTicks = TIMEOUT)
    public void crippledTraderNeitherDrinksNorDropsPotionsAtNight(GameTestHelper context) {
        // 两个流浪商人，夜里都想喝隐身药水。手好的那个喝下去隐身；主手废了的那个不起这个目标，脚下没有药水，也不隐身。
        Mob healthy = mob(context, EntityTypes.WANDERING_TRADER, LEFT_SPOT);
        Mob crippled = mob(context, EntityTypes.WANDERING_TRADER, RIGHT_SPOT);
        context.runAfterDelay(BIRTH_TICKS, () -> {
            cripple(crippled);
            context.runAfterDelay(TRADER_WATCH_TICKS, () -> {
                context.assertTrue(healthy.isInvisible(), "手好的商人夜里没有喝隐身药水，这条测不到");
                context.assertTrue(!crippled.isInvisible(), "主手废了的商人还是喝上了隐身药水");
                List<ItemEntity> potions = items(context, crippled);
                context.assertTrue(potions.isEmpty(), "主手废了的商人脚下掉了药水：" + potions.size() + " 瓶");
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void crippledWitchGetsNoPotionAndDropsNone(GameTestHelper context) {
        // 两只着火的女巫都想喝防火药。手好的那只喝上防火；主手废了的那只拿不起药瓶，喝完手里是空的，没有防火，地上也没有药瓶。
        Witch healthy = (Witch) mob(context, EntityTypes.WITCH, LEFT_SPOT);
        Witch crippled = (Witch) mob(context, EntityTypes.WITCH, RIGHT_SPOT);
        healthy.setNoAi(true /* aiDisabled */);
        crippled.setNoAi(true /* aiDisabled */);
        context.runAfterDelay(BIRTH_TICKS, () -> {
            cripple(crippled);
            healthy.igniteForSeconds(WITCH_WATCH_TICKS / 20f);
            crippled.igniteForSeconds(WITCH_WATCH_TICKS / 20f);
            context.runAfterDelay(WITCH_WATCH_TICKS, () -> {
                context.assertTrue(healthy.hasEffect(MobEffects.FIRE_RESISTANCE), "手好的女巫着火没有喝防火药，这条测不到");
                context.assertTrue(!crippled.hasEffect(MobEffects.FIRE_RESISTANCE), "主手废了的女巫还是喝上了防火药");
                List<ItemEntity> potions = items(context, crippled);
                context.assertTrue(potions.isEmpty(), "主手废了的女巫脚下掉了药瓶：" + potions.size() + " 瓶");
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void crippledVillagerShowsNoTrades(GameTestHelper context) {
        // 玩家拿着东西站在跟前时，手好的村民会把货物轮流拿在主手里亮给他看；主手废了的不亮（亮出来的那份是凭空变的，会掉在地上）。
        Villager healthy = (Villager) mob(context, EntityTypes.VILLAGER, LEFT_SPOT);
        Villager crippled = (Villager) mob(context, EntityTypes.VILLAGER, RIGHT_SPOT);
        context.runAfterDelay(BIRTH_TICKS, () -> {
            cripple(crippled);
            context.runAfterDelay(SETTLE_TICKS, () -> {
                var behavior = new ShowTradesToPlayer(400, 1600);
                context.assertTrue(behavior.checkExtraStartConditions(context.getLevel(), lookedAt(context, healthy)),
                        "手好的村民没有起亮货物的动作，这条测不到");
                context.assertTrue(!behavior.checkExtraStartConditions(context.getLevel(), lookedAt(context, crippled)),
                        "主手废了的村民还要亮货物");
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void crippledHandKeepsWhatNeverDropsButCannotUseIt(GameTestHelper context) {
        // 掉落率为 0 的东西（货郎的收纳袋、剧情道具这一类）手废时不掉：留在手里，但这只手用不了。
        // 同一个卫道士：主手的盾掉落率设 0，副手的铁斧照原版掉落率；两只手都打废。盾留在手里、举不起来，铁斧照常掉在脚下。
        // 对照：手好的卫道士拿同样的盾，能举起来。
        Mob crippled = mob(context, EntityTypes.VINDICATOR, RIGHT_SPOT);
        Mob healthy = mob(context, EntityTypes.VINDICATOR, LEFT_SPOT);
        for (Mob each : List.of(crippled, healthy)) {
            each.setNoAi(true /* aiDisabled */);
            each.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
            each.setDropChance(EquipmentSlot.MAINHAND, 0);
        }
        crippled.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_AXE));
        context.runAfterDelay(BIRTH_TICKS, () -> {
            cripple(crippled);
            hit(crippled, "left_hand", LEFT_HAND_HP);
            context.runAfterDelay(SETTLE_TICKS, () -> {
                context.assertTrue(crippled.getMainHandItem().is(Items.SHIELD), "掉落率为 0 的盾不该从废了的手里掉出来");
                context.assertTrue(dropped(context, crippled, Items.SHIELD).isEmpty(), "地上不该有盾");
                context.assertTrue(crippled.getOffhandItem().isEmpty()
                        && dropped(context, crippled, Items.IRON_AXE).size() == 1, "照原版掉落率的铁斧应当照常掉在脚下");
                healthy.startUsingItem(InteractionHand.MAIN_HAND);
                context.assertTrue(healthy.isUsingItem(), "手好的卫道士举不起盾，这条测不到");
                crippled.startUsingItem(InteractionHand.MAIN_HAND);
                context.assertTrue(!crippled.isUsingItem(), "废了的手还举得起盾");
                dropped(context, crippled, Items.IRON_AXE).forEach(ItemEntity::discard);
                context.succeed();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void crippledHandDropsZeroChanceWeaponOnce(GameTestHelper context) {
        // 剧情人物的兵器掉落率是 0（打死不掉），但手断了要掉下来、玩家能缴械（用户 12-16 定「掉一次」）。
        // 卫道士主手铁剑、副手盾，掉落率都设 0；两只手都打废。剑掉在脚下正好一把，盾（道具）留在手里；
        // 再等一阵，地上还是一把、手里还是空的（没人再往手里放东西就不会再掉）。
        Mob crippled = mob(context, EntityTypes.VINDICATOR, RIGHT_SPOT);
        crippled.setNoAi(true /* aiDisabled */);
        crippled.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        crippled.setDropChance(EquipmentSlot.MAINHAND, 0);
        crippled.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        crippled.setDropChance(EquipmentSlot.OFFHAND, 0);
        context.runAfterDelay(BIRTH_TICKS, () -> {
            cripple(crippled);
            hit(crippled, "left_hand", LEFT_HAND_HP);
            context.runAfterDelay(SETTLE_TICKS, () -> {
                context.assertTrue(crippled.getMainHandItem().isEmpty(), "掉落率为 0 的铁剑还在废了的手里");
                context.assertTrue(dropped(context, crippled, Items.IRON_SWORD).size() == 1, "地上应当正好一把铁剑");
                context.assertTrue(crippled.getOffhandItem().is(Items.SHIELD), "掉落率为 0 的盾（道具）不该掉");
                context.runAfterDelay(RECHECK_TICKS, () -> {
                    context.assertTrue(dropped(context, crippled, Items.IRON_SWORD).size() == 1,
                            "再等一阵地上不该多出铁剑");
                    context.assertTrue(crippled.getMainHandItem().isEmpty(), "没人补发，手里应当一直空着");
                    dropped(context, crippled, Items.IRON_SWORD).forEach(ItemEntity::discard);
                    context.succeed();
                });
            });
        });
    }

    private static Mob mob(GameTestHelper context, EntityType<? extends Mob> type, BlockPos spot) {
        // 惯用右手、不消失；出生时类人附属给它绑人体。
        Mob mob = context.spawn(type, spot);
        mob.setLeftHanded(false /* leftHanded */);
        mob.setPersistenceRequired();
        return mob;
    }

    private static void cripple(LivingEntity target) {
        // 右手（惯用手、主手）打到零：手废。
        hit(target, "right_hand", RIGHT_HAND_HP);
    }

    private static void hit(LivingEntity target, String partId, double hp) {
        // 指定部位的直接伤害，剂量就是身体 HP。
        var source = target.level().damageSources().generic();
        VanillaDamageFabric.damageDirect(new VanillaDamageFabric.DirectDamage(target, source, partId, hp))
                .orElseThrow();
    }

    private static List<ItemEntity> dropped(GameTestHelper context, LivingEntity around, Item item) {
        return context.getLevel().getEntitiesOfClass(ItemEntity.class, around.getBoundingBox().inflate(LOOK_AROUND),
                entity -> entity.getItem().is(item));
    }

    private static List<ItemEntity> items(GameTestHelper context, LivingEntity around) {
        return context.getLevel().getEntitiesOfClass(ItemEntity.class, around.getBoundingBox().inflate(LOOK_AROUND),
                item -> item.getItem().is(Items.POTION));
    }

    private static Villager lookedAt(GameTestHelper context, Villager villager) {
        // 一个拿着绿宝石、站在村民跟前的玩家，记作村民正在打交道的对象。
        ServerPlayer player = TestPlayers.detached(context.getLevel(), "trade_watcher_" + villager.getId());
        player.setPos(villager.position().add(1, 0, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
        villager.getBrain().setMemory(MemoryModuleType.INTERACTION_TARGET, player);
        return villager;
    }
}
