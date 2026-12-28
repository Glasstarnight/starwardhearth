package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.recipe.MirrorRechargeRecipe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 观星镜回炉的扣料结算。
 *
 * <p><b>为什么需要这个监听器</b>：原版 {@code ResultSlot#onTake} 在取走产物时只会对每个
 * 非空的合成格固定扣 1 个物品；而回炉按「放了多少星尘就补几层」一次补多层时，必须从同一格
 * 扣掉多个星尘。{@code Recipe#getRemainingItems} 也表达不了这件事：原版会先把每格各扣 1 个，
 * 再把返回值与扣完后的余量合并，负数量不可用。因此这里在
 * {@link PlayerEvent.ItemCraftedEvent} 里（原版逐格扣 1 之前触发）先按
 * {@link MirrorRechargeRecipe#consumedDust(CraftingContainer)} 的口径把多出来的消耗补扣掉；
 * 随后原版仍会对每个非空材料格各扣 1 个，合起来正好等于应消耗的数量。</p>
 *
 * <p>扣除后多余的星尘留在合成格里；只有「材料格数比应扣数量还多」时，多出来的整叠
 * 才会移到玩家背包（否则原版会对那些格子也各扣 1 个，超出应消耗数量）。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MirrorRechargeCraftHandler {

    /** 工具类，禁止实例化。 */
    private MirrorRechargeCraftHandler() {
    }

    /**
     * 玩家取走观星镜回炉产物时，把应消耗的星尘补扣到正确数量。
     *
     * @param event 合成事件（在结果槽被取走时触发，早于原版逐格扣料）
     */
    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        // 只在服务端结算；客户端格子由原版槽位同步覆盖
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // 只处理本模组回炉配方产出的观星镜；其它配方不动
        if (!event.getCrafting().is(ModItems.STARGAZING_MIRROR.get())) {
            return;
        }
        // Forge 在这里给的是 Container，实际实例是合成菜单的 CraftingContainer；
        // 不是合成格（例如别的模组的合成站）就不碰，交还原版处理
        if (!(event.getInventory() instanceof CraftingContainer grid)) {
            return;
        }
        int consume = MirrorRechargeRecipe.consumedDust(grid);
        if (consume <= 0) {
            return;
        }
        // 材料格数：镜子以外的非空格（consumedDust > 0 已保证这些格全是充能材料）
        int dustStacks = 0;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack stack = grid.getItem(i);
            if (!stack.isEmpty() && !stack.is(ModItems.STARGAZING_MIRROR.get())) {
                dustStacks++;
            }
        }
        if (dustStacks > consume) {
            // 原版会对每个非空材料格各扣 1 个，格数多于应扣数量时会多扣：
            // 只留前 consume 个材料格给原版扣，其余整叠退到玩家背包（或掉在脚边）
            int kept = 0;
            for (int i = 0; i < grid.getContainerSize(); i++) {
                ItemStack stack = grid.getItem(i);
                if (stack.isEmpty() || stack.is(ModItems.STARGAZING_MIRROR.get())) {
                    continue;
                }
                if (kept < consume) {
                    kept++;
                    continue;
                }
                grid.setItem(i, ItemStack.EMPTY);
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
            return;
        }
        // 格数不超过应扣数量：先在格内预扣掉多出来的 consume - dustStacks 个，
        // 每格至少留 1 个给原版扣；原版再每格扣 1 后总计正好 consume 个
        int extra = consume - dustStacks;
        for (int i = 0; i < grid.getContainerSize() && extra > 0; i++) {
            ItemStack stack = grid.getItem(i);
            if (stack.isEmpty() || stack.is(ModItems.STARGAZING_MIRROR.get())) {
                continue;
            }
            int removable = stack.getCount() - 1;
            int take = Math.min(removable, extra);
            if (take > 0) {
                stack.shrink(take);
                grid.setItem(i, stack);
                extra -= take;
            }
        }
    }
}
