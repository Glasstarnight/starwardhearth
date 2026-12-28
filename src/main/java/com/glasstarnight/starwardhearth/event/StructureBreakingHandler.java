package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.domain.DomainApiEvents;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 星核破坏入口：三重职责。
 *
 * <ol>
 *     <li><b>首次挖掘完成时解除结构</b>（与车万女仆祭坛一致）——取消本次破坏，方块留在原地，
 *         下一次挖掘才真正破坏掉落；</li>
 *     <li><b>仅拥有者可破坏</b>（可配置，默认关闭）——开启后生存模式里只有星核的拥有者能拆它，
 *         创造模式无视该限制（服主要能清掉摆错的星核）；</li>
 *     <li><b>创造模式补发精准采集掉落</b>——原版创造模式破坏方块不走 {@code Block#playerDestroy}，
 *         会让“精准采集带走星星信息”凭空失效。</li>
 * </ol>
 *
 * <p><b>为什么这几件事挤在一个监听器里</b>：它们都必须在“方块真的要被移除之前”决定，
 * 而且顺序固定——<b>先验权限（②），再解除结构（①），最后才是掉落（③）</b>。
 * 拆成多个监听器就得靠优先级去猜执行顺序，挤在一处反而最不容易出错。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class StructureBreakingHandler {

    /** 工具类，禁止实例化。 */
    private StructureBreakingHandler() {
    }

    /**
     * 在方块即将被破坏时拦截。
     *
     * <p>BreakEvent 只在服务端触发；取消后 Forge 会向客户端补发方块更新，
     * 因此客户端不会真的把方块挖掉。</p>
     *
     * <p><b>为什么排在最低优先级</b>：一旦有别的模组（领地 / 保护类）取消这次破坏，
     * Forge 就不会再把事件分发给后续监听者——我们排在最后，就能保证“只有方块真的会被移除时”
     * 才动手（尤其是创造模式补发掉落，否则会变成“事件被取消、物品却掉出来”的复制漏洞）。</p>
     *
     * @param event Forge 的方块破坏事件
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        // BreakEvent 的 level 是 LevelAccessor，服务端实际为 Level
        Level level = (Level) event.getLevel();
        Player player = event.getPlayer();
        BlockPos pos = event.getPos();

        // 结构搜索只做一次，权限判定与解除流程共用同一份结果（ownerOnly 开启时原先是两遍）；
        // findActivatedCore 已按方块类型过滤，普通方块到这里就是 O(1)。
        BlockPos corePos = MultiblockStructure.findActivatedCore(level, pos);

        // 步骤一：权限校验。命中不通过就直接取消，方块一动不动、结构也不解除。
        // 放在“解除结构”之前，是因为解除结构伴随音效与动作栏提示——
        // 如果先解除再拒绝，玩家会看到“结构已解除”却挖不动方块，极其费解。
        if (!canBreak(level, pos, player, corePos, event.getState())) {
            event.setCanceled(true);
            return;
        }

        if (corePos != null) {
            // 首次挖掘完成：解除结构，方块保留。
            // 注意这里必须 return——方块还在，这次破坏没有真正发生，谈不上掉落。
            // （若玩家挖的是结构成员方块，解除后成员也会还原回原方块，同样不该掉落。）
            MultiblockStructure.deactivate(level, corePos, player);
            event.setCanceled(true);
            return;
        }

        // 走到这里说明没有任何已激活结构牵涉其中，方块会被真正破坏。
        // 领域动作前置事件放在这里：权限与结构处理已经放行、其他模组的低优先级保护也大多跑完，
        // 只在方块真的会被移除时通知附属，避免“主模组自己拦下破坏却已经收费”。
        if (player instanceof ServerPlayer serverPlayer
                && DomainApiEvents.fireBlockBreakAction(serverPlayer, pos)) {
            event.setCanceled(true);
            return;
        }
        // 创造模式缺少 playerDestroy 这一环，这里补上“精准采集带走星星”的掉落。
        if (level instanceof ServerLevel serverLevel) {
            patchCreativeDrop(serverLevel, event);
        }
    }

    /**
     * 判断玩家是否有权破坏这个坐标上的方块。
     *
     * <p>规则（按顺序短路）：</p>
     * <ul>
     *     <li>配置 {@code stargazing.breakOwnerOnly} 关闭（**默认**）→ 谁都能拆；</li>
     *     <li>创造模式 → 无条件放行（服主 / 建造者要能直接清掉摆错的星核）；</li>
     *     <li>坐标既不是星核、也不属于任何已激活结构 → 放行（本模组只管自己的方块）；</li>
     *     <li>命中的星核没有拥有者（发射器放置 / 极旧的存档）→ 放行，不能因数据缺失把人锁在外面；</li>
     *     <li>否则只有拥有者本人能拆。<b>结构成员方块同样受保护</b>——否则绕开星核去挖底座
     *         就能间接拆掉别人的星引，保护形同虚设。</li>
     * </ul>
     *
     * <p>规则的纯判定在 {@link StarBreakRules}（五条短路分支由 {@code Selftest} 覆盖），
     * 这里只负责从世界与玩家身上取事实。</p>
     *
     * @param level   所在世界
     * @param pos     被破坏的方块坐标
     * @param player  破坏方块的玩家
     * @param corePos 该坐标所属的已激活星核；无关方块为 {@code null}（调用方已查过一次）
     * @param state   被破坏方块的状态（取自事件，避免再查一次世界）
     * @return 允许破坏返回 {@code true}
     */
    private static boolean canBreak(Level level, BlockPos pos, Player player,
                                    @Nullable BlockPos corePos, BlockState state) {
        // 配置关闭 / 创造模式：直接放行（挖普通方块是高频事件）
        if (StarBreakRules.isExempt(Config.breakOwnerOnly, player.isCreative())) {
            return true;
        }
        // 结构搜索由调用方做过一次，这里复用；判定本身在 StarBreakRules（纯函数），
        // 这里只负责把「本模组方块 / 有主 / 是否本人」三个事实取出来。
        BlockPos ownerPos = corePos != null ? corePos : pos;
        StarCoreBlockEntity core = level.getBlockEntity(ownerPos) instanceof StarCoreBlockEntity found
                ? found : null;
        boolean hasOwner = core != null
                && StarBreakRules.hasOwnerInfo(core.getStarOwnerUuid(), core.getStarOwner());
        boolean owner = core != null && core.isOwnedBy(
                player.getGameProfile().getId().toString(), player.getGameProfile().getName());
        boolean modBlock = corePos != null || state.is(ModBlocks.STAR_CORE.get());
        if (StarBreakRules.canBreak(modBlock, hasOwner, owner)) {
            return true;
        }
        // 动作栏提示“这是别人的星引”：给玩家明确反馈，而不是“挖了没反应”
        player.displayClientMessage(
                Component.translatable("message.starwardhearth.break.not_owner"), true);
        return false;
    }

    /**
     * 创造模式破坏星核时补发“携带星星信息”的掉落。
     *
     * <p>只处理「玩家在创造模式 + 目标就是星核本身 + 手里是带精准采集的工具」这一种情况，
     * 其余情形一概不碰：生存模式的掉落由 {@code StarCoreBlock#playerDestroy} 负责，
     * 重复补发会变成复制物品。</p>
     *
     * @param level 服务端世界
     * @param event 方块破坏事件
     */
    private static void patchCreativeDrop(ServerLevel level, BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        if (!player.isCreative()) {
            return;
        }
        if (!level.getBlockState(event.getPos()).is(ModBlocks.STAR_CORE.get())) {
            return;
        }
        ItemStack tool = player.getMainHandItem();
        // dropCarriedStarCore 内部已判精准采集 + 是否真的带星星信息；不满足时什么都不做，
        // 创造模式本来就不掉物品，保持原版观感。
        StarCoreBlock.dropCarriedStarCore(level, event.getPos(), tool);
    }
}
