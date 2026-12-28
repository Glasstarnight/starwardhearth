package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 阻止 Carry On（搬运）搬起「已激活」的星核控制器。
 *
 * <p>需求：<b>未激活的星核可以被搬，已激活的星核不可被搬</b>。Carry On 的黑名单只按
 * 方块种类（{@code Block}）判定、不区分方块状态（{@code activated}），因此无法靠其
 * 黑名单实现“按状态拦截”。本类改为在 <b>比 Carry On 更高的事件优先级</b>上拦截：</p>
 *
 * <p>Carry On 在 {@code CommonEvents#onBlockClick}（{@code @SubscribeEvent(priority = HIGH)}）
 * 处理 {@code RightClickBlock}，其第一步就是 {@code if (event.isCanceled()) return;}。
 * 本类用 {@link EventPriority#HIGHEST} 抢先执行——当目标是「已激活星核 + 玩家空手」时
 * 直接 {@code event.setCanceled(true)}，Carry On 随后看到已取消便放弃搬运。未激活星核、
 * 手持物品右键都不拦截，因此未激活星核照常可被 Carry On 搬起。</p>
 *
 * <p><b>为何同时补跑星核交互：</b>取消 {@code RightClickBlock} 会连带阻止原版
 * {@code Block#use}，而「空手右键已激活星核」正是本模组改名（蹲下）/ 观星（站在星核上）
 * 的入口。拦截后手动调 {@link StarCoreBlock#use} 把它们照常跑一遍，避免为了挡 Carry On
 * 而把自己的功能一起挡掉。这两个功能都由 {@code StarCoreBlock#use} 内部分支决定，
 * 手动调用与正常路径行为一致。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarryOnBlockHandler {

    /** 工具类，禁止实例化。 */
    private CarryOnBlockHandler() {
    }

    /**
     * 拦截对已激活星核的「空手右键」，阻止 Carry On 搬运；同时补跑星核自身的交互
     * （改名 / 观星），保证本模组功能不被误伤。
     *
     * <p><b>关于 {@code @SuppressWarnings("deprecation")}</b>：取消事件后需要手动补跑
     * {@code BlockState#use} 才能保住改名/观星，而 1.20.1 的 {@code BlockBehaviour#use}
     * 带 {@code @Deprecated}（原版不希望外部直接调用），但此处正是唯一的正确时机——
     * 取消 {@code RightClickBlock} 后原版不会再走 {@code use}，只能由我们手动触发。显式
     * 抑制弃用警告，行为不做任何改变。</p>
     *
     * @param event 右键方块事件
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    @SuppressWarnings("deprecation")
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        Player player = event.getEntity();
        BlockState state = level.getBlockState(event.getPos());

        // 只针对“已激活的星核”且“主手为空”的情况：
        // - 未激活星核不拦（Carry On 正常搬，符合“未激活可搬”）
        // - 手持物品不拦（手持星引之钥右键是激活操作，与本拦截无关）
        if (!state.is(ModBlocks.STAR_CORE.get())
                || !state.getValue(StarCoreBlock.ACTIVATED)
                || !player.getMainHandItem().isEmpty()) {
            return;
        }

        // 先取消事件：Carry On（优先级 HIGH，晚于本类）会因 isCanceled 而放弃搬运，
        // 原版 Block#use 也会被跳过——所以紧接着手动补跑改名 / 观星交互。
        event.setCanceled(true);

        // 副手事件只拦、不补跑：Forge 的 RightClickBlock 对主手与副手各触发一次，
        // 而“空手”判据只看主手，副手事件同样成立。两边都补跑时，同一次右键会把
        // StarCoreBlock#use 跑两遍（记录请求发双份、第二份会把“已恢复显示”盖成
        // “这是你自己的星引”）。改名 / 观星本来也只认主手，副手没有要补跑的东西。
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }

        // 手动补跑星核交互，保持“空手右键已激活星核 → 改名 / 观星”的原行为。
        // 星核 use 内部只认主手，这里传 MAIN_HAND 与其一致。
        InteractionResult result = state.use(level, player, InteractionHand.MAIN_HAND, event.getHitVec());
        // 把补跑结果写回事件：SUCCESS 会让 startUseItem / 服务端 useItemOn 直接结束，
        // 不再继续走副手那一次；PASS（这次右键星核没做任何事）也原样传下去，
        // 副手事件同样只拦不补跑，不会产生第二次 use。
        event.setCancellationResult(result);
    }
}
