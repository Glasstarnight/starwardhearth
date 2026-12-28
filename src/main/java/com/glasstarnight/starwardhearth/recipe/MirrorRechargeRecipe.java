package com.glasstarnight.starwardhearth.recipe;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.item.StargazingMirrorItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * 观星镜的「回炉」配方：一面镜子 + 一叠星尘 → 同一面镜子，充能补上去。
 *
 * <p><b>为什么必须是特殊配方（{@link CustomRecipe}）而不是普通 JSON</b>：
 * 原版合成配方的输出是固定物品，无法把输入镜子的 <b>绑定信息（NBT）</b> 带到输出上，
 * 也无法按「输入星尘的堆叠数量」决定补几层。这里用 {@code assemble} 直接复制输入镜子的
 * NBT，再改写充能层数，因此绑定不会丢、一格放多少星尘就补多少层（按
 * {@code mirror.chargeItemCount} 折算）。</p>
 *
 * <p><b>扣料不在本类完成</b>：原版结果槽取走产物时只会对每个非空合成格固定扣 1 个，
 * 而一叠星尘补多层时要扣多个；{@code getRemainingItems} 的返回值又会和「扣完 1 个后的余量」
 * 合并，无法表达「从同一格多扣几个」。所以实际扣料由
 * {@code event/MirrorRechargeCraftHandler} 在 {@code PlayerEvent.ItemCraftedEvent} 里、
 * 原版逐格扣 1 之前按 {@link #consumedDust(CraftingContainer)} 的结果补扣。</p>
 *
 * <p><b>副作用（已知并接受）</b>：{@code isSpecial()} 为 {@code true} 的配方
 * <b>不会出现在配方书里</b>，玩家得从物品提示或星引手记得知这个摆法。这是换取
 * 「不丢绑定 + 精确控量」的代价。</p>
 *
 * <p><b>匹配规则</b>：输入里必须<b>恰好一面</b>镜子，其余格子全部是同一种充能材料，
 * 且这面镜子还没充满。镜子已满时不匹配——避免玩家白放一堆星尘、结果什么都没变。</p>
 */
public class MirrorRechargeRecipe extends CustomRecipe {

    /**
     * @param id       配方 ID
     * @param category 配方书分类（本配方不进配方书，仅登记用）
     */
    public MirrorRechargeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    /**
     * 判断这一份摆放是否构成「给镜子充能」。
     *
     * @param container 合成格
     * @param level     所在世界（本配方不依赖世界状态）
     * @return 恰好一面未满的镜子 + 至少足够补一层的充能材料时返回 {@code true}
     */
    @Override
    public boolean matches(CraftingContainer container, Level level) {
        Scan scan = scan(container);
        return scan.valid() && scan.gain() > 0 && scan.currentCharge() < StargazingMirrorItem.maxCharge();
    }

    /**
     * 生成输出：复制输入镜子（绑定信息一并带过去），把充能补到上限为止。
     *
     * @param container      合成格
     * @param registryAccess 注册表访问（本配方用不到）
     * @return 补过充能的同一面镜子；输入非法时返回空
     */
    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess registryAccess) {
        Scan scan = scan(container);
        if (!scan.valid() || scan.mirror() == null) {
            return ItemStack.EMPTY;
        }
        // copy() 会连整段 NBT（绑定星核的身份与维度）一起复制，这正是「回炉不丢绑定」的关键
        ItemStack output = scan.mirror().copy();
        output.setCount(1);
        int target = Math.min(StargazingMirrorItem.maxCharge(), scan.currentCharge() + scan.layersToAdd());
        StargazingMirrorItem.setCharge(output, target);
        return output;
    }

    /**
     * 这一份摆放实际要消耗几个充能材料。
     *
     * <p>输出按缺口封顶，多放的材料不能吃掉：应扣数量 = 实际补的层数 × 每层材料数。
     * 事件处理器与 {@link #assemble} 共用这条口径，避免「补 N 层、扣 M 个」再次分叉。
     * 返回 0 表示这份摆放不构成本配方（或镜子已满 / 材料不够补一层）。</p>
     *
     * @param container 合成格
     * @return 应消耗的材料个数（不合法时为 0）
     */
    public static int consumedDust(CraftingContainer container) {
        Scan scan = scan(container);
        if (!scan.valid()) {
            return 0;
        }
        return scan.consumedDust();
    }

    /**
     * 至少要能摆下「镜子 + 一格材料」。
     *
     * @param width  合成格宽
     * @param height 合成格高
     * @return 能摆下时返回 {@code true}
     */
    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    /**
     * 本配方没有固定产物，配方书据此不展示它（与「原料进、才知道产出什么」的特殊配方一致）。
     *
     * @param registryAccess 注册表访问
     * @return 空物品
     */
    @Override
    public ItemStack getResultItem(RegistryAccess registryAccess) {
        return ItemStack.EMPTY;
    }

    /**
     * 序列化器：复用原版的 {@code SimpleCraftingRecipeSerializer}，不需要自己的 JSON 解析。
     *
     * @return 本配方类型的序列化器
     */
    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.MIRROR_RECHARGE.get();
    }

    /**
     * 扫描合成格，得到「哪面镜子、几份材料、是否合法」。
     *
     * @param container 合成格
     * @return 扫描结果（不合法时 {@link Scan#valid()} 为 {@code false}）
     */
    private static Scan scan(CraftingContainer container) {
        ItemStack mirror = null;
        int chargeItemCount = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.is(ModItems.STARGAZING_MIRROR.get())) {
                // 两面镜子叠在合成格里没有意义：绑定信息不同，输出只能选一面
                if (mirror != null) {
                    return Scan.INVALID;
                }
                mirror = stack;
            } else if (isChargeItem(stack)) {
                chargeItemCount += stack.getCount();
            } else {
                // 混进任何无关物品都不成立（否则会变成「随便放点什么都能充能」）
                return Scan.INVALID;
            }
        }
        if (mirror == null || chargeItemCount <= 0) {
            return Scan.INVALID;
        }
        return new Scan(mirror, chargeItemCount, true);
    }

    /**
     * 判断某件物品是不是当前配置认可的充能材料。
     *
     * <p>配置里写的是注册 ID 字符串，解析失败（写错 / 物品未注册）时一律视为「不是」，
     * 让配方安静地不匹配，而不是在合成时抛异常。</p>
     *
     * @param stack 合成格里的物品
     * @return 是充能材料时返回 {@code true}
     */
    private static boolean isChargeItem(ItemStack stack) {
        // tryParse 而不是 new ResourceLocation：后者在 1.20.1 已标记为待删除，
        // 且非法 ID 会抛异常；tryParse 直接把坏配置变成 null，正好当「没有可用材料」
        ResourceLocation id = ResourceLocation.tryParse(Config.mirrorChargeItem);
        if (id == null) {
            return false;
        }
        Item configured = ForgeRegistries.ITEMS.getValue(id);
        return configured != null && stack.is(configured);
    }

    /**
     * 一次扫描的结果。
     *
     * @param mirror      找到的那面镜子；不合法时为 {@code null}
     * @param dustCount   充能材料的总个数
     * @param valid       这一份摆放是否构成本配方
     */
    private record Scan(@Nullable ItemStack mirror, int dustCount, boolean valid) {

        /** 不合法时的占位结果。 */
        private static final Scan INVALID = new Scan(null, 0, false);

        /**
         * 这面镜子当前的充能层数。
         *
         * @return 层数（没有镜子时 0）
         */
        private int currentCharge() {
            return mirror == null ? 0 : StargazingMirrorItem.charge(mirror);
        }

        /**
         * 这一份摆放能补几层：材料总个数 ÷ 每层消耗个数（至少 1）。
         *
         * @return 可补层数
         */
        private int gain() {
            int per = Math.max(1, Config.mirrorChargeItemCount);
            return dustCount / per;
        }

        /**
         * 这次回炉实际补的层数：不超过材料能折算出的层数，也不超过充能上限的缺口。
         *
         * @return 实际补的层数（不合法、已满或材料不够时为 0）
         */
        private int layersToAdd() {
            if (!valid) {
                return 0;
            }
            int missing = StargazingMirrorItem.maxCharge() - currentCharge();
            if (missing <= 0) {
                return 0;
            }
            return Math.min(gain(), missing);
        }

        /**
         * 按实际补的层数折算应扣的材料个数。
         *
         * @return 应扣材料个数（不合法时为 0）
         */
        private int consumedDust() {
            int per = Math.max(1, Config.mirrorChargeItemCount);
            return layersToAdd() * per;
        }
    }
}
