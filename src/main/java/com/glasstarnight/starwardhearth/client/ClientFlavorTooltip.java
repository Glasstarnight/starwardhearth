package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.network.FlavorDefinitionsMessage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * 物品 tooltip 里的**风味材料提示**（纯客户端）。
 *
 * <p>风味材料是“任意物品”（原版物品也算），所以不能像物品描述那样按注册名拼翻译键——
 * 必须拿物品去反向查风味定义：{@link ClientFlavorDefinitions#matching(ItemStack)}。
 * 命中的每种风味列一段：风味名一行，下面每条效果一行，前面用 {@code +} / {@code -}
 * 标出正负面（绿色 / 红色），与悬停框的配色保持一致。</p>
 *
 * <p>只读服务端下发的展示数据，不判断“当前是否已附加”，也不碰任何服务端规则——
 * 它回答的问题只是“这件东西能当什么材料、会带来什么”。</p>
 *
 * <p><b>星核物品另走一个入口</b>：{@link #appendAttachedFlavors(List, AppliedFlavors)}
 * 显示的是“这颗星核**已经**挂了什么”，数据直接从物品 NBT 读（风味随物品走），
 * 不依赖“这件物品能不能当材料”。两者共用同一套配色与文本。</p>
 */
public final class ClientFlavorTooltip {

    /** 工具类，禁止实例化。 */
    private ClientFlavorTooltip() {
    }

    /**
     * 给 tooltip 追加风味材料提示（没有命中时什么都不加）。
     *
     * @param event 物品提示事件（客户端，列表可变）
     */
    public static void append(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<FlavorDefinitionsMessage.Display> flavors = ClientFlavorDefinitions.matching(stack);
        if (flavors.isEmpty()) {
            return;
        }
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Component.translatable("hud.starwardhearth.flavor.materials")
                .withStyle(ChatFormatting.GRAY));
        for (FlavorDefinitionsMessage.Display display : flavors) {
            String name = display.name().resolve(language);
            if (!name.isEmpty()) {
                tooltip.add(Component.literal(" " + name).withStyle(ChatFormatting.GOLD));
            }
            for (FlavorDefinitionsMessage.Line line : display.lines()) {
                MutableComponent row = effectLine(line, language, display.maxLevel());
                if (row != null) {
                    tooltip.add(row);
                }
            }
        }
    }

    /**
     * 给**星核物品**的 tooltip 追加“已附加的风味”。
     *
     * <p>风味随精准采集跟着物品走，所以物品态本来就有这份数据（{@code BlockEntityTag.flavors}）；
     * 这里只负责把它按悬停框的版式列出来：风味名金色 + 等级、效果行 {@code +}/{@code -}
     * 绿红。风味定义来自服务端下发的 {@link ClientFlavorDefinitions}；还没收到下发时退化成
     * 显示风化 ID，不让整段空掉。</p>
     *
     * @param tooltip 提示文本列表（原地追加）
     * @param applied 已附加的风味（可为空）
     */
    public static void appendAttachedFlavors(List<Component> tooltip, AppliedFlavors applied) {
        Map<ResourceLocation, Integer> levels = applied.levels();
        if (levels.isEmpty()) {
            return;
        }
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        tooltip.add(Component.translatable("item.starwardhearth.star_core.flavors")
                .withStyle(ChatFormatting.GRAY));
        for (Map.Entry<ResourceLocation, Integer> entry : levels.entrySet()) {
            FlavorDefinitionsMessage.Display display = ClientFlavorDefinitions.byId(entry.getKey());
            String name = display == null ? entry.getKey().getPath() : display.name().resolve(language);
            if (name.isEmpty()) {
                name = entry.getKey().getPath();
            }
            tooltip.add(Component.literal(" " + name + " ")
                    .append(Component.translatable("item.starwardhearth.star_core.flavor_level",
                            entry.getValue()))
                    .withStyle(ChatFormatting.GOLD));
            if (display == null) {
                continue;
            }
            for (FlavorDefinitionsMessage.Line line : display.lines()) {
                MutableComponent row = effectLine(line, language, display.maxLevel());
                if (row != null) {
                    tooltip.add(row);
                }
            }
        }
    }

    /**
     * 取一种风味在当前语言下的展示名（风味结晶的动态物品名用）。
     *
     * <p>调用方是 {@code FlavorCrystalItem#getName}，可能发生在渲染线程；这里只读客户端
     * 已经缓存的展示数据，不发网络请求，也不碰服务端。</p>
     *
     * @param id 风味 ID
     * @return 展示名；还没收到定义 / 定义里没有它时返回空串
     */
    public static String displayName(ResourceLocation id) {
        FlavorDefinitionsMessage.Display display = ClientFlavorDefinitions.byId(id);
        if (display == null) {
            return "";
        }
        return display.name().resolve(Minecraft.getInstance().getLanguageManager().getSelected());
    }

    /**
     * 给**风味结晶**的 tooltip 追加“这种风味 + 它的效果行”。
     *
     * <p>与星核物品的“已附加风味”共用同一套配色，但结晶只代表 1 级，所以不显示等级；
     * 风味已被数据包删除时只留一行灰字（写明 ID），让玩家知道这枚结晶为什么贴不回去。</p>
     *
     * @param tooltip 提示文本列表（原地追加）
     * @param id      结晶携带的风味 ID
     */
    public static void appendCrystalFlavor(List<Component> tooltip, ResourceLocation id) {
        FlavorDefinitionsMessage.Display display = ClientFlavorDefinitions.byId(id);
        if (display == null) {
            tooltip.add(Component.translatable("item.starwardhearth.flavor_crystal.unknown", id.toString())
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        String name = display.name().resolve(language);
        if (!name.isEmpty()) {
            tooltip.add(Component.literal(" " + name).withStyle(ChatFormatting.GOLD));
        }
        for (FlavorDefinitionsMessage.Line line : display.lines()) {
            MutableComponent row = effectLine(line, language, display.maxLevel());
            if (row != null) {
                tooltip.add(row);
            }
        }
    }

    /**
     * 渲染一条效果行：正负号 + 绿红色 + （可选）「不随等级」标注。
     *
     * <p><b>为什么由客户端标注而不是让数据包写进文案</b>：{@code per_level: false} 的效果在服务端
     * 就是 {@code scalesWithLevel() == false}，这个值随定义包一起下发（{@code Line.scales}）。
     * 客户端据此统一标注，数据包作者就不必在每种风味里手写一遍，也不会写漏——写漏时玩家会以为
     * 代价真的会随等级涨，正好反了。</p>
     *
     * <p><b>为什么要求 {@code maxLevel > 1} 才标</b>：等级上限是 1 的风味本来就升不上去，它的每一条
     * 都不会随等级变化；不加这个条件，「无拘」这类单级风味的每一行都会挂一句「不随等级」，
     * 等于什么都没说。</p>
     *
     * @param line     效果行（文本 / 正负 / 是否随等级）
     * @param language 当前语言代码
     * @param maxLevel 所属风味的等级上限
     * @return 渲染好的行；文本为空时返回 {@code null}（调用方跳过这一行）
     */
    @Nullable
    private static MutableComponent effectLine(FlavorDefinitionsMessage.Line line, String language,
                                               int maxLevel) {
        String text = line.text().resolve(language);
        if (text.isEmpty()) {
            return null;
        }
        // 正负号与颜色：与星核悬停框同一套语义（正面绿、负面红）
        MutableComponent row = Component.literal("  " + (line.positive() ? "+ " : "- ") + text)
                .withStyle(line.positive() ? ChatFormatting.GREEN : ChatFormatting.RED);
        if (maxLevel > 1 && !line.scales()) {
            // 标注用深灰，不抢正负面配色的信息位
            row.append(Component.translatable("hud.starwardhearth.flavor.fixed_level")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return row;
    }
}
