package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.client.ClientFlavorTooltip;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * 物品描述（tooltip）的唯一入口。
 *
 * <p>本模组所有物品的描述都从语言文件读取，键按物品注册名自动拼装：
 * {@code item.starwardhearth.<注册名>.desc}（例如星引之钥为
 * {@code item.starwardhearth.star_key.desc}）。好处是<b>新增物品不需要改本类</b>，
 * 只要在 {@code lang/zh_cn.json} 与 {@code lang/en_us.json} 各补一条键即可。</p>
 *
 * <p><b>值为空（或键缺失）时整行不显示</b>——所以描述文案还没想好时，可以先在语言文件里
 * 写空字符串占位，游戏里不会多出一行空气。想写多行时在值里用 {@code \n} 分行
 * （JSON 里写成 {@code "\\n"}）。</p>
 *
 * <p>插入位置：{@code ItemTooltipEvent} 触发时 tooltip 的第一行固定是物品名，
 * 因此把描述插在 index 1；这样星核这类自带追加行的物品，描述会排在星星信息之前、
 * 紧贴物品名。</p>
 *
 * <p><b>风味材料提示</b>：本模组物品之后，还会追加“这件物品能当哪些风味材料、
 * 会带来哪些效果（含正负面）”——那部分对所有物品生效（风味材料可以是任意物品），
 * 数据来自客户端缓存，所以走 {@link DistExecutor} 只在客户端执行。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ItemDescriptionHandler {

    /** 描述键前缀：与物品名共用 {@code item.<命名空间>.<注册名>} 的前半段。 */
    private static final String DESC_PREFIX = "item." + StarwardHearth.MOD_ID + ".";

    /** 描述键后缀：拼出来是 {@code item.starwardhearth.<注册名>.desc}。 */
    private static final String DESC_SUFFIX = ".desc";

    /** 工具类，禁止实例化。 */
    private ItemDescriptionHandler() {
    }

    /**
     * 给物品追加描述与风味材料提示（悬停提示）。
     *
     * @param event 物品提示事件（Forge 在构造 tooltip 列表后触发，列表可变）
     */
    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        appendDescription(event);
        // 风味材料提示是纯客户端数据（ClientFlavorDefinitions），用 DistExecutor 隔离
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFlavorTooltip.append(event));
    }

    /**
     * 追加本模组物品的一句话描述。
     *
     * <p>只处理 {@code starwardhearth} 命名空间下的物品，其它模组与原版物品一律不碰。
     * 翻译键为空字符串或键没写时直接跳过，不插入空行——这也是“先留位置、以后再填文案”的
     * 实现方式。</p>
     *
     * @param event 物品提示事件
     */
    private static void appendDescription(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        // 未注册（理论上不会出现）或不是本模组的物品：不处理
        if (id == null || !StarwardHearth.MOD_ID.equals(id.getNamespace())) {
            return;
        }
        String key = DESC_PREFIX + id.getPath() + DESC_SUFFIX;
        Component description = Component.translatable(key).withStyle(ChatFormatting.GRAY);
        // 键缺失时 translatable 会把 key 原样作为文本返回，与空字符串一样视为“文案还没填”
        String plain = description.getString();
        if (plain.isBlank() || plain.equals(key)) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        // 第一行是物品名，描述紧跟其后；tooltip 意外为空时退回末尾插入，避免越界
        tooltip.add(Math.min(1, tooltip.size()), description);
    }
}
