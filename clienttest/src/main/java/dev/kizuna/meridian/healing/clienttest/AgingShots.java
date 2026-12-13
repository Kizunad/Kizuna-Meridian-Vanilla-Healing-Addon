package dev.kizuna.meridian.healing.clienttest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.kizuna.inventoryui.client.status.StatusIcons;
import dev.kizuna.inventoryui.client.status.StatusLayout;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/**
 * 衰老三档各拍一张：玩家打开背包，鼠标停在状态栏的衰老图标上，看图标、名字、等级和这一档的说明。
 * 玩家身上是真的人体，但年纪轻，寿元摆不到八成；这里用原版 /effect 直接给效果，只看显示。
 * 治疗附属不会撤它：不是它挂的效果它不动。
 */
final class AgingShots {
    private static final String EFFECT = "meridian_vanilla_healing:aging";
    private static final int TIERS = 3;
    private static final int OPEN_TICKS = 10;
    private static final int HOVER_TICKS = 5;
    private static final int LAYOUT_WAIT_TICKS = 40;

    private AgingShots() {
        // 只有静态入口。
    }

    // 不带「隐藏粒子」：原版命令藏粒子时连图标一起藏（showIcon 跟着 visible 走）。
    static void shoot(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("gamemode survival @a");
        context.runOnClient(client -> {
            if (client.gui.hud.isHidden()) {
                client.gui.hud.toggle();
            }
        });
        for (int amplifier = 0; amplifier < TIERS; amplifier++) {
            world.getServer().runCommand("effect clear @a");
            world.getServer().runCommand(String.format(Locale.ROOT, "effect give @a %s infinite %d",
                    EFFECT, amplifier));
            context.getInput().pressKey(options -> options.keyInventory);
            context.waitTicks(OPEN_TICKS);
            hoverFirstStatus(context);
            context.waitTicks(HOVER_TICKS);
            context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false /* clearSentMsgHistory */));
            context.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "aging_%d", amplifier + 1))
                    .disableCounterPrefix());
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            context.waitTicks(OPEN_TICKS);
        }
    }

    private static void hoverFirstStatus(ClientGameTestContext context) {
        // 身上只有这一个效果，占第一格；格子坐标是界面坐标，鼠标要的是窗口像素。
        // 效果从服务端同步过来、界面排一帧都要时间：最多等两秒。
        for (int tick = 0; tick < LAYOUT_WAIT_TICKS
                && context.computeOnClient(client -> StatusIcons.lastLayout().cells().isEmpty()); tick++) {
            context.waitTick();
        }
        String state = context.computeOnClient(client -> "界面 " + client.gui.screen()
                + "，身上效果 " + client.player.getActiveEffects()
                + "，排版 " + StatusIcons.lastLayout());
        System.out.println("AGING_SHOT " + state);
        if (context.computeOnClient(client -> StatusIcons.lastLayout().cells().isEmpty())) {
            context.takeScreenshot(TestScreenshotOptions.of("aging_debug").disableCounterPrefix());
            throw new AssertionError("背包里状态栏没有排出衰老图标：" + state);
        }
        double[] cursor = context.computeOnClient(client -> {
            List<StatusLayout.Area> cells = StatusIcons.lastLayout().cells();
            StatusLayout.Area cell = cells.getFirst();
            double scale = client.getWindow().getGuiScale();
            return new double[] {(cell.left() + StatusLayout.FRAME_PIXELS / 2.0) * scale,
                (cell.top() + StatusLayout.FRAME_PIXELS / 2.0) * scale};
        });
        context.getInput().setCursorPos(cursor[0], cursor[1]);
    }
}
