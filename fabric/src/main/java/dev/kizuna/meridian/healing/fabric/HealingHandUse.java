package dev.kizuna.meridian.healing.fabric;

import dev.kizuna.backpack3d.api.HandUse;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;

/**
 * 把「这只手能不能拿东西」登记给 BS3D 的挂件取用。判定就是本附属的伤残手规则（{@link InjuryFabric#cannotHold}）：
 * 这只手归零了就拿不住，没有第二套口径。原因按左右手给翻译键。
 */
public final class HealingHandUse {
    public static final String MOD_ID = "meridian_vanilla_healing";
    public static final String RIGHT_CRIPPLED = "meridian_vanilla_healing.hand_use.right_crippled";
    public static final String LEFT_CRIPPLED = "meridian_vanilla_healing.hand_use.left_crippled";

    private HealingHandUse() {}

    static void register() {
        HandUse.register(MOD_ID, HealingHandUse::check);
    }

    /** BS3D 在服务端主线程上问；只读伤势负担，不改状态。 */
    public static HandUse.Verdict check(ServerPlayer player, InteractionHand hand) {
        EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        if (!InjuryFabric.cannotHold(player, slot)) {
            return HandUse.Verdict.USABLE;
        }
        boolean leftHand = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.LEFT);
        return HandUse.Verdict.blocked(leftHand ? LEFT_CRIPPLED : RIGHT_CRIPPLED);
    }
}
