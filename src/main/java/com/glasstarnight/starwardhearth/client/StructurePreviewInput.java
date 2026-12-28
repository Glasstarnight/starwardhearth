package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.network.CycleStructurePreviewMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 客户端「建造预览」的滚轮切换输入。
 *
 * <p><b>为什么滚轮要自己拦</b>：滚轮默认是切物品栏，而且服务端读不到滚轮（它不是按键包）。
 * 这里在 {@link InputEvent.MouseScrollingEvent} 里判断“手持星引之钥（+ 默认要蹲下）”——
 * 条件满足且确实有可切的预览目标才吃掉滚轮，发一条 {@link CycleStructurePreviewMessage}；
 * 其余场合滚轮照常切物品栏。蹲下这一条由配置 {@code preview.cycleNeedsSneak} 控制。</p>
 *
 * <p><b>切换目标怎么来</b>：预览已经打开时一律切<b>当前预览的锚点</b>（
 * {@link ClientStructurePreview#corePos()}）——玩家此时已经蹲下在摆方块、视线落在某个缺失
 * 线框上，常常根本不再压着星核，旧规则（必须准星对准星核）会导致“滚轮没反应”。只有在还没
 * 打开预览时，才退回“准星指着未激活星核就用它”的老路径（第一次滚轮也能顺手把预览叫出来）。</p>
 *
 * <p>方向约定与原版滚轮一致：向上滚（delta &gt; 0）= 上一份，向下滚 = 下一份。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructurePreviewInput {

    /** 工具类，禁止实例化。 */
    private StructurePreviewInput() {
    }

    /**
     * 蹲下 + 手持星引之钥时，用滚轮切换预览候选。
     *
     * <p>预览打开后不再要求准星对准星核（否则玩家一低头摆砖就切不动配方）；预览没打开时，
     * 仍只对准星指着未激活星核的场合生效，避免玩家在空地上蹲着滚轮被白白吃掉。</p>
     *
     * @param event 滚轮事件
     */
    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.screen != null) {
            return;
        }
        // 硬条件：主手是钥匙（身份凭证）；蹲下默认也要，但可以在配置里关掉
        if (!player.getMainHandItem().is(ModItems.STAR_KEY.get())) {
            return;
        }
        if (Config.previewCycleNeedsSneak && !player.isShiftKeyDown()) {
            return;
        }
        BlockPos pos = scrollingTarget(minecraft);
        if (pos == null) {
            // 没在预览、也没对着未激活星核：这滚轮不是给预览的，让原版照常切物品栏
            return;
        }
        // 吃掉滚轮，交给服务端切换（服务端会复核目标与距离）
        event.setCanceled(true);
        // 向下滚（delta < 0）= 下一份，向上滚 = 上一份
        ModNetwork.sendToServer(new CycleStructurePreviewMessage(pos, event.getScrollDelta() < 0.0D));
    }

    /**
     * 取这次滚轮应该切哪一台星核的预览。
     *
     * <p>优先级：会话开着 → 预览锚点；否则 → 准星指着的未激活星核。
     * 预览锚点优先是刻意的：玩家一边搭一边切配方时，准星多半正对着某个缺失线框（空气），
     * 甚至已经抬头越过了整座结构，按“必须对准星核”就会静默失败。</p>
     *
     * <p>这里判的是 {@link ClientStructurePreview#isActive()} 而不是 {@code isValid()}：
     * 滚到一份<b>已经搭好</b>的配方时服务端下发的是空条目，会话依然是开的；若按“有没有可画
     * 条目”来判，滚轮会在那一份上突然放行去切物品栏，再也翻不回来。</p>
     *
     * @param minecraft 客户端实例
     * @return 可以切换的星核坐标；这次滚轮与预览无关时返回 {@code null}
     */
    @Nullable
    private static BlockPos scrollingTarget(Minecraft minecraft) {
        if (ClientStructurePreview.isActive()) {
            return ClientStructurePreview.corePos();
        }
        if (!(minecraft.hitResult instanceof BlockHitResult hit)) {
            return null;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = minecraft.level.getBlockState(pos);
        // 已激活的星核没有可搭的东西，不接管滚轮
        if (!state.is(ModBlocks.STAR_CORE.get()) || state.getValue(StarCoreBlock.ACTIVATED)) {
            return null;
        }
        return pos;
    }
}
