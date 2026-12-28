package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import net.minecraftforge.event.furnace.FurnaceFuelBurnTimeEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 落星尘的燃料用途。
 *
 * <p>落星尘可以当燃料烧，燃烧时间为原版煤炭的<b>一半</b>：煤炭 1600 tick
 * （正好烧 8 个物品），落星尘就是 800 tick（烧 4 个物品）。</p>
 *
 * <p><b>为什么用事件而不是物品子类</b>：Forge 在计算出物品的原版燃烧值之后、
 * 真正交给熔炉之前会触发 {@link FurnaceFuelBurnTimeEvent}（由
 * {@code ForgeEventFactory.getItemBurnTime} 发出），在事件里调用
 * {@code setBurnTime} 即可覆盖。这样落星尘继续是普通 {@code Item}，
 * 不必为它单独写一个只为了燃料值的物品子类。</p>
 *
 * <p>事件只在熔炉「需要装填新燃料」时才算一次燃烧值（不是每 tick），
 * 对性能没有可感知的影响；判断只比对物品本身（{@code ItemStack#is}），不读 NBT。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarDustFuelHandler {

    /** 原版煤炭的燃烧时间（tick）——1600 tick 恰好烧 8 个物品。 */
    private static final int COAL_BURN_TICKS = 1600;

    /** 落星尘的燃烧时间：煤炭的一半，800 tick = 烧 4 个物品。 */
    private static final int STAR_DUST_BURN_TICKS = COAL_BURN_TICKS / 2;

    /** 工具类，禁止实例化。 */
    private StarDustFuelHandler() {
    }

    /**
     * 把落星尘登记为可燃烧物品。
     *
     * <p>只认本模组的落星尘，其它物品（包括同样走到这个事件的其它模组物品）
     * 一律不碰——不设置燃烧值时熔炉按原版逻辑处理。</p>
     *
     * @param event 燃料燃烧值判定事件（在服务端计算燃料时触发）
     */
    @SubscribeEvent
    public static void onFuelBurnTime(FurnaceFuelBurnTimeEvent event) {
        if (event.getItemStack().is(ModItems.STAR_DUST.get())) {
            event.setBurnTime(STAR_DUST_BURN_TICKS);
        }
    }
}
