package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.client.ClientFlavorTooltip;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 风味结晶：从星核上取下的一级风味，能重新贴回任意星核。
 *
 * <p><b>为什么是“1 枚 = 1 级”</b>：结晶的 NBT 里只记风味 ID、不记等级。这样同一种风味的
 * 结晶无论什么时候取的都完全相等，原版堆叠规则就能把它们叠成一摞（{@code stacksTo(64)}）；
 * 如果 NBT 带上等级，1 级与 3 级就是两种物品，背包会碎成一堆互不相让的单件。
 * 等级由**数量**表达：取下 3 级 = 弹 3 枚，丢回几枚就升几级，与材料附加的
 * “数量 = 升级步数”完全同构。</p>
 *
 * <p><b>不存等级后如何知道是什么风味</b>：NBT 只写一个 {@code flavor}（风味 ID）。
 * 展示名必须查风味定义——服务端有 {@link FlavorRegistry}，客户端有服务端下发的
 * {@code ClientFlavorDefinitions}（联机服读不到服务器 {@code data/} 目录），
 * 因此 {@link #getName(ItemStack)} 与 tooltip 都走 {@code DistExecutor}，专用服务器不加载客户端类。</p>
 *
 * <p><b>物品本身没有右键逻辑</b>：贴回星核的唯一入口是“把结晶丢到星核上方”，
 * 与材料附加共用 {@code event/FlavorTossHandler} 的落地判定。</p>
 */
public class FlavorCrystalItem extends Item {

    /** NBT 键：这枚结晶携带的风味 ID。 */
    public static final String KEY_FLAVOR = "flavor";

    /**
     * 构造风味结晶物品。
     *
     * @param properties 物品属性
     */
    public FlavorCrystalItem(Properties properties) {
        super(properties);
    }

    /**
     * 按风味 ID 造一枚结晶。
     *
     * @param flavorId 风味 ID
     * @return 1 枚结晶物品（带 {@link #KEY_FLAVOR}）
     */
    public static ItemStack create(ResourceLocation flavorId) {
        ItemStack stack = new ItemStack(ModItems.FLAVOR_CRYSTAL.get());
        stack.getOrCreateTag().putString(KEY_FLAVOR, flavorId.toString());
        return stack;
    }

    /**
     * 读出这枚结晶携带的风味 ID。
     *
     * @param stack 结晶物品
     * @return 风味 ID；空物品 / 没有这段 NBT / ID 非法时返回 {@code null}
     */
    @Nullable
    public static ResourceLocation flavorOf(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) {
            return null;
        }
        CompoundTag tag = stack.getTag();
        return tag == null ? null : ResourceLocation.tryParse(tag.getString(KEY_FLAVOR));
    }

    /**
     * 显示名：默认“风味结晶”，带着风味时改写成“风味结晶（探索）”之类。
     *
     * <p>只改显示、不改翻译键：{@code getDescriptionId()} 仍是
     * {@code item.starwardhearth.flavor_crystal}，物品栏排序 / 命令里的 ID 不受影响。</p>
     *
     * @param stack 当前物品
     * @return 显示名
     */
    @Override
    public Component getName(ItemStack stack) {
        ResourceLocation id = flavorOf(stack);
        if (id == null) {
            return super.getName(stack);
        }
        String name = resolveDisplayName(id);
        if (name.isEmpty()) {
            return super.getName(stack);
        }
        return Component.translatable("item.starwardhearth.flavor_crystal.named", name);
    }

    /**
     * 解析风味展示名：客户端走服务端下发的定义，服务端退化成 {@code en_us}（或第一条）。
     *
     * <p>服务端没有“当前语言”，这里只是为了命令 / 日志里别显示成一串 ID，
     * 真正的玩家可见文案全部由客户端那边取。</p>
     *
     * @param id 风味 ID
     * @return 展示名；两边都查不到时返回空串
     */
    private static String resolveDisplayName(ResourceLocation id) {
        String client = DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                () -> () -> ClientFlavorTooltip.displayName(id));
        if (client != null && !client.isEmpty()) {
            return client;
        }
        FlavorType type = FlavorRegistry.byId(id);
        return type == null ? "" : type.name().resolve(FlavorText.FALLBACK_LANGUAGE);
    }

    /**
     * 追加物品提示：这种风味的名字与效果行（正面绿 / 负面红）。
     *
     * <p>效果文本来自服务端下发的风味定义，因此渲染那段走 {@code DistExecutor}，
     * 专用服务器不加载客户端类。风味已被数据包删除时只留一行灰字说明。</p>
     *
     * @param stack   当前物品
     * @param level   所在世界（客户端手持时可能为空）
     * @param tooltip 提示文本列表
     * @param flag    提示详细程度标志
     */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ResourceLocation id = flavorOf(stack);
        if (id == null) {
            return;
        }
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientFlavorTooltip.appendCrystalFlavor(tooltip, id));
    }
}
