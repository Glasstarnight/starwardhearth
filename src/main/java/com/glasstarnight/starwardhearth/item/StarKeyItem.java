package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import com.glasstarnight.starwardhearth.multiblock.StructurePreviewService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 星引之钥：激活星引结构的“钥匙”，同时兼任建造预览的开关。
 *
 * <p><b>为什么预览入口必须在这里、而不是 {@code StarCoreBlock#use}</b>：原版
 * {@code Minecraft#startUseItem} 的规则是“蹲下 + 手持物品 → 只调用物品的 {@code use}，
 * 不调用方块的 {@code use}”（否则蹲下放方块会误开箱子）。所以玩家蹲下、手持钥匙、右键星核时，
 * 服务端收到的是一次 {@code ServerboundUseItemPacket}，{@code StarCoreBlock#use} 根本不会被
 * 调用。</p>
 *
 * <p>又因为 {@code Item#use} 拿不到命中方块（与原版 {@code useOn} 不同），这里用
 * {@link Player#pick} 按准星补一次射线检测——玩家本来就是对着星核点的，结果与原版
 * {@code useItemOn} 的命中一致。</p>
 *
 * <p>预览本身由服务端 {@link StructurePreviewService} 计算并单播回触发者；客户端收到包后
 * 才画线框，所以两端都 return {@code SUCCESS} 只为挥手反馈，不影响世界。</p>
 *
 * <p><b>已激活的星核走解除结构</b>：蹲下 + 钥匙右键已激活星核时原版同样只调用物品 use，
 * 这里与服务端的 {@code StarCoreBlock#use}（不蹲下时）统一转给
 * {@link MultiblockStructure#deactivateByKey}——解除只让星核停止工作，星核方块与星星信息
 * 都保留，玩家改造后可以重新激活。</p>
 *
 * <p><b>右键是开关，滚轮是翻页</b>：再次蹲下右键同一台星核即关闭预览（明确的退出方式）；
 * 预览打开后由客户端 {@code StructurePreviewInput} 在“蹲下 + 手持钥匙”时拦下滚轮并发
 * {@code CycleStructurePreviewMessage}——<b>不必再对准星核</b>，服务端把会话序号 +1 / -1。</p>
 */
public class StarKeyItem extends Item {

    /**
     * 射线检测距离（格）。取 5 格：略宽于生存的 4.5，容得下准星在星核边缘时的一点点偏差。
     */
    private static final double REACH = 5.0D;

    /**
     * @param properties 物品属性
     */
    public StarKeyItem(Properties properties) {
        super(properties);
    }

    /**
     * 蹲下 + 手持星引之钥右键星核：未激活 → 打开 / 关闭建造预览（再点一次关闭）；
     * 已激活 → 解除结构（星核与星星信息保留，见 {@link MultiblockStructure#deactivateByKey}）。
     *
     * <p>1.20.1 的 {@code Item#use} 返回 {@link InteractionResultHolder}&lt;{@link ItemStack}&gt;
     * 而不是 {@code InteractionResult}，所以这里按原版约定把“手里那叠”原样包回去。</p>
     *
     * @param level  所在世界
     * @param player 右键的玩家
     * @param hand   使用的手
     * @return 命中星核时 {@code success}，否则 {@code pass}
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // 只认主手；不蹲下时这仍是一把“普通的激活钥匙”，不在物品路径上做任何事
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        if (!(player.pick(REACH, 0.0F, false) instanceof BlockHitResult hit)) {
            return InteractionResultHolder.pass(stack);
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(ModBlocks.STAR_CORE.get())) {
            return InteractionResultHolder.pass(stack);
        }
        // 客户端只做挥手反馈；真正算配方、下发预览的是服务端（客户端没有服务端数据包）
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            // 未激活 = 开关建造预览；已激活 = 解除结构（蹲下 + 钥匙也走物品 use，方块 use 不会触发）
            if (state.getValue(StarCoreBlock.ACTIVATED)) {
                if (level instanceof ServerLevel serverLevel) {
                    MultiblockStructure.deactivateByKey(serverPlayer, serverLevel, pos);
                }
            } else {
                StructurePreviewService.show(serverPlayer, level, pos);
            }
        }
        return InteractionResultHolder.success(stack);
    }
}
