package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.client.ClientFlavorTooltip;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 星核的物品形式。
 *
 * <p><b>为什么需要这个子类</b>：星核是一台「携带星星信息」的方块（对齐 Waystones 的
 * 指路石碑），用附有精准采集的工具破坏时，掉落物会带上一段 {@code BlockEntityTag}
 * （星星身份 UUID / 自定义名 / 公有私有；**星引等级不随物品走**——它只与星引结构有关，
 * 重新激活时按新结构重算）。原版 {@link BlockItem} 在放置时会自动
 * 把那段 NBT 灌回新方块实体，因此“搬家不丢星星”本身不需要额外代码；这里额外做三件事：</p>
 * <ol>
 *     <li><b>把星星信息显示在物品提示里</b>——否则玩家分不清背包里两台星核分别是哪颗星；</li>
 *     <li><b>放置时写入拥有者</b>——拥有者由“谁放下”决定（见 {@link #claimForPlacer}），
 *         不随物品传承，于是搬运后的星核对新主人天然可见可改；</li>
 *     <li><b>放置前剔除不该随物品走的字段</b>——激活状态与成员清单属于运行时状态 /
 *         绝对坐标，等级属于星引结构，若被人为写进物品 NBT，必须在落地前丢掉
 *         （详见 {@link #place}）。</li>
 * </ol>
 *
 * <p>提示文案走 lang 键，中英文各显示各的；名字本身由
 * {@link StarCoreBlockEntity#starDisplayName(CompoundTag)} 拼装，与观星时看到的名字同源。</p>
 */
public class StarCoreItem extends BlockItem {

    /**
     * 构造星核物品。
     *
     * @param block      关联的星核方块
     * @param properties 物品属性
     */
    public StarCoreItem(Block block, Properties properties) {
        super(block, properties);
    }

    /**
     * 放置方块：先剔除不该随物品走的字段，放置成功后再把放置者写成这颗星的拥有者。
     *
     * <p>原版 {@link BlockItem} 放置时会把整段 {@code BlockEntityTag} 合并进方块实体存档。
     * 星星信息该带，但另外三个键不能带：</p>
     * <ul>
     *     <li>{@code activated}：搬家后必须重新组结构激活；带着它会出现“方块亮着、
     *         但活跃注册表里没有这台星核”的诡异状态；</li>
     *     <li>{@code members}：这是**绝对坐标**清单，跟着物品走会在下次解除时去还原
     *         一堆与这台星核无关的方块。</li>
     *     <li>{@code level}：星引等级只与星引结构有关（被 json 定义），激活时按新结构
     *         重算；旧版本的掉落物可能还带着它，放置前一并丢掉。</li>
     * </ul>
     * <p>正常掉落流程（{@code StarCoreBlock.dropCarriedStarCore}）本来就不写这三个键，
     * 这里兜的是“物品 NBT 被命令 / 其它模组改写”的情况，属于纵深防御。清理作用在**副本**上，
     * 不会波及可能与本物品共享 tag 的其它堆叠。</p>
     *
     * @param context 放置上下文
     * @return 原版放置结果
     */
    @Override
    public InteractionResult place(BlockPlaceContext context) {
        ItemStack stack = context.getItemInHand();
        CompoundTag star = StarCoreBlockEntity.starTagOf(stack);
        if (star != null && StarCoreBlockEntity.hasNonCarriableKeys(star)) {
            StarCoreBlockEntity.attachStarTag(stack, StarCoreBlockEntity.withoutNonCarriableKeys(star));
        }
        InteractionResult result = super.place(context);
        // 只有真的放下了才谈“谁放的”：FAIL 表示位置不合法 / 被保护等，方块并不存在。
        // 不用 consumesAction()（1.20.1 里它的语义还包含 CONSUME），直接排除 FAIL
        if (result != InteractionResult.FAIL) {
            claimForPlacer(context);
        }
        return result;
    }

    /**
     * 把放置者写成落点星核的拥有者（**拥有者在这里决定，不在激活时**）。
     *
     * <p>为什么放在放置而不是激活：一个人可能把星核放下、过很久才有空搭结构激活，
     * 期间可能是别人路过激活的。若把拥有者绑在“激活者”身上，就会出现
     * “我放的星核、别人搭台子激活，结果我成了路人”的情况。以“谁放下”为准更符合直觉，
     * 也与 Waystones 的“石碑归属放下的那个人”一致。</p>
     *
     * <p>只在服务端做（客户端没有权威数据），且只在落点确实是本物品关联的星核方块时做。
     * 空白的星核物品也照样认主——它的身份会在首次激活时生成，但拥有者此时已经写好。</p>
     *
     * @param context 放置上下文（提供世界、玩家、落点）
     */
    private void claimForPlacer(BlockPlaceContext context) {
        Level level = context.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            // 客户端只负责表现，拥有者写入一律由服务端做
            return;
        }
        Player player = context.getPlayer();
        if (player == null) {
            // 发射器 / 命令放置没有玩家：保留空拥有者，留给首次激活者认领
            return;
        }
        // 落点定位：放置成功后方块位于“点击位置”或“点击面相邻格”。
        // 先看点击位置，不是星核再看相邻格——与原版放置的方向一致。
        Block block = getBlock();
        BlockPos pos = context.getClickedPos();
        if (!serverLevel.getBlockState(pos).is(block)) {
            BlockPos adjacent = pos.relative(context.getClickedFace());
            if (!serverLevel.getBlockState(adjacent).is(block)) {
                // 两种情况都不是本方块（放置被顶替 / 有别的模组插手），不认主
                return;
            }
            pos = adjacent;
        }
        if (serverLevel.getBlockEntity(pos) instanceof StarCoreBlockEntity core) {
            core.claimBy(player.getGameProfile().getName(),
                    player.getGameProfile().getId().toString());
            // 放置时序：方块实体的风味来自物品的 BlockEntityTag，灌入发生在 setBlock 之后——
            // 此时方块实体的 onLoad 早已跑完（那一次同步包里还没有风味）。这里在灌入之后
            // 重新算净结果并推一次原版方块实体更新包，未激活的星核才能正确显示风味与净结果。
            core.refreshDisplay();
        }
    }

    /**
     * 追加物品提示：星星名字、公有 / 私有、以及**已附加的风味**。
     *
     * <p>只在物品真的带着星星信息时才追加，空白星核保持原版的一行名字，不啰嗦。
     * <b>不再显示拥有者</b>：拥有者由放置者决定，物品上根本没有这个信息。
     * <b>也不显示等级</b>：星核（物品）没有等级的说法——星引等级只与星引结构有关
     * （被 json 定义），随激活时的结构重算，不随物品搬运。</p>
     *
     * <p><b>风味必须显示</b>：风味是随物品走的三样信息之一（名字 / 公有位 / 风味），
     * 但旧版 tooltip 只列了前两样——搬进背包的星核看不出自己挂了什么，只能放下再对准它
     * 看悬停框。数据就在 {@code BlockEntityTag.flavors} 里，纯客户端可读；风味名与效果文本
     * 来自服务端下发的 {@link com.glasstarnight.starwardhearth.client.ClientFlavorDefinitions}，
     * 因此渲染那段走 {@code DistExecutor}，专用服务器不加载客户端类。</p>
     *
     * <p><b>删掉的两行灰字</b>（「放到新位置重新激活…」「放下即成为它的拥有者」）是机制
     * 说明而不是玩家需要的信息，占了 tooltip 却没人看；机制交给星引手记。</p>
     *
     * @param stack   当前物品
     * @param level   所在世界（客户端手持时可能为空）
     * @param tooltip 提示文本列表
     * @param flag    提示详细程度标志
     */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        CompoundTag star = StarCoreBlockEntity.starTagOf(stack);
        if (!StarCoreBlockEntity.hasStarInfoIn(star)) {
            // 没带星星的普通星核：不额外显示任何东西
            return;
        }
        // 第一行：这颗星现在叫什么（自定义名 / “无名星引”）
        tooltip.add(Component.translatable("item.starwardhearth.star_core.star",
                StarCoreBlockEntity.starDisplayName(star)).withStyle(ChatFormatting.AQUA));
        // 第二行：可见范围。这决定“别人能不能在星空里看见它”，是玩家最关心的信息之一
        tooltip.add(Component.translatable(StarCoreBlockEntity.starPublicOf(star)
                        ? "item.starwardhearth.star_core.visibility.public"
                        : "item.starwardhearth.star_core.visibility.private")
                .withStyle(ChatFormatting.GRAY));
        // 已附加的风味：风味随物品走，搬走后至少要能在背包里看出来
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFlavorTooltip
                .appendAttachedFlavors(tooltip, StarCoreBlockEntity.flavorsOf(star)));
    }
}
