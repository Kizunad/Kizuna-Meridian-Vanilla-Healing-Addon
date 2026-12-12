package dev.kizuna.meridian.healing.test;

import dev.kizuna.backpack3d.api.HandUse;
import dev.kizuna.meridian.healing.fabric.HealingHandUse;
import dev.kizuna.meridian.healing.fabric.InjuryFabric;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.GameType;

import java.util.Map;

/**
 * BS3D 的持物手登记口问到的就是本附属的伤残手规则：手归零拿不住，只是受伤还拿得住。
 * 走 {@link HandUse#check}，同时证明本附属在启动时登记上了。样例身体每个部位上限 100，
 * 另带两个完好部位，免得投影出来的血条是零。
 */
public final class HandUseGameTest {
    @GameTest
    public void zeroedHandCannotHoldAndFollowsTheMainArm(GameTestHelper context) {
        // 惯用右手、右手归零：主手拿不住（原因是右手），副手能用。
        ServerPlayer player = TestPlayers.detached(context.getLevel(), "hand_use_right");
        player.setGameMode(GameType.SURVIVAL);
        HealingGameTest.bindNamed(player, Map.of("right_hand", 0.0, "chest", 100.0, "head", 100.0));
        InjuryFabric.tick(player);
        expect(context, player, InteractionHand.MAIN_HAND, HandUse.Verdict.blocked(HealingHandUse.RIGHT_CRIPPLED));
        expect(context, player, InteractionHand.OFF_HAND, HandUse.Verdict.USABLE);
        // 改成惯用左手：废的还是右手，这时右手是副手。
        player.setMainArm(HumanoidArm.LEFT);
        expect(context, player, InteractionHand.MAIN_HAND, HandUse.Verdict.USABLE);
        expect(context, player, InteractionHand.OFF_HAND, HandUse.Verdict.blocked(HealingHandUse.RIGHT_CRIPPLED));
        player.discard();
        context.succeed();
    }

    @GameTest
    public void injuredHandStillHoldsZeroedLeftDoesNot(GameTestHelper context) {
        // 右手只是受伤（30/100）照样拿得住；左手归零，副手拿不住，原因是左手。
        ServerPlayer player = TestPlayers.detached(context.getLevel(), "hand_use_left");
        player.setGameMode(GameType.SURVIVAL);
        HealingGameTest.bindNamed(player,
                Map.of("right_hand", 30.0, "left_hand", 0.0, "chest", 100.0, "head", 100.0));
        InjuryFabric.tick(player);
        expect(context, player, InteractionHand.MAIN_HAND, HandUse.Verdict.USABLE);
        expect(context, player, InteractionHand.OFF_HAND, HandUse.Verdict.blocked(HealingHandUse.LEFT_CRIPPLED));
        player.discard();
        context.succeed();
    }

    private static void expect(GameTestHelper context, ServerPlayer player, InteractionHand hand,
                               HandUse.Verdict expected) {
        HandUse.Verdict actual = HandUse.check(player, hand);
        context.assertTrue(actual.equals(expected),
                player.getMainArm() + " 惯用手的 " + hand + " 应当是 " + expected + "，实际 " + actual);
    }
}
