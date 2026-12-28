package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.flavor.StarStats;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

/**
 * 传送费用的检查与扣除。
 *
 * <p><b>先检查、后扣除</b>：{@link #canPay} 在传送前回答“付不付得起”，付不起就拒绝；
 * {@link #pay} 只在传送**成功之后**调用——跨维度可能被其它模组或世界规则拦下，
 * 先扣再传会让玩家白损失。</p>
 *
 * <p><b>只服务普通星核传送</b>：引路星不是星核，按既有约定不结算任何代价，
 * 调用点只在 {@code StarTeleportHandler} 的普通分支。</p>
 *
 * <p>费用来自出发星核的 {@link StarStats#toll()}；玩家没站在星核上时出发属性是
 * {@link StarStats#EMPTY}，自然不收费。</p>
 */
public final class TeleportToll {

    /** 工具类，禁止实例化。 */
    private TeleportToll() {
    }

    /**
     * 检查玩家是否付得起这次传送的费用。
     *
     * @param player 发起传送的玩家
     * @param stats  出发星核的星核面属性
     * @return 付得起（或没有费用）返回 {@code true}
     */
    public static boolean canPay(ServerPlayer player, StarStats stats) {
        StarStats.TollSpec toll = stats.toll();
        if (toll.isEmpty()) {
            return true;
        }
        if (player.getFoodData().getFoodLevel() < toll.hunger()) {
            return false;
        }
        if (player.experienceLevel < toll.experience()) {
            return false;
        }
        for (Map.Entry<ResourceLocation, Integer> entry : toll.items().entrySet()) {
            Item item = ForgeRegistries.ITEMS.getValue(entry.getKey());
            if (item == null || player.getInventory().countItem(item) < entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 扣除传送费用（只在传送成功后调用）。
     *
     * @param player 发起传送的玩家
     * @param stats  出发星核的星核面属性
     */
    public static void pay(ServerPlayer player, StarStats stats) {
        StarStats.TollSpec toll = stats.toll();
        if (toll.hunger() > 0) {
            player.getFoodData().setFoodLevel(
                    Math.max(0, player.getFoodData().getFoodLevel() - toll.hunger()));
        }
        if (toll.experience() > 0) {
            // 负数扣级；原版实现会在降到 0 级时把经验清零，不会出现负等级
            player.giveExperienceLevels(-toll.experience());
        }
        for (Map.Entry<ResourceLocation, Integer> entry : toll.items().entrySet()) {
            Item item = ForgeRegistries.ITEMS.getValue(entry.getKey());
            if (item != null) {
                consume(player, item, entry.getValue());
            }
        }
        // 效果代价：扣费成功后施加。它不参与 canPay——「传完会虚弱」不构成「付不起」
        if (toll.effect() != null) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(toll.effect());
            if (effect != null) {
                player.addEffect(new MobEffectInstance(effect, toll.durationTicks(),
                        0, false, true, true));
            }
        }
    }

    /**
     * 从背包里扣掉指定数量的物品（跨多个堆叠累计）。
     *
     * @param player 玩家
     * @param item   物品
     * @param count  数量
     */
    private static void consume(ServerPlayer player, Item item, int count) {
        int remaining = count;
        for (int i = 0; i < player.getInventory().getContainerSize() && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int take = Math.min(stack.getCount(), remaining);
                stack.shrink(take);
                remaining -= take;
            }
        }
    }
}
