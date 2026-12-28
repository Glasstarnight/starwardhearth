package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.teleport.AstralMirrorTeleport;
import com.glasstarnight.starwardhearth.teleport.TeleportFailure;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * 观星镜：把一台星引「装进背包」的道具。
 *
 * <p><b>它只是传送的另一个入口，不是第二条传送链路</b>：真正把人送过去的仍然是
 * {@link AstralMirrorTeleport}（内部复用 {@code StarTeleportHandler#travel} 的落点搜索、
 * 实物校验、规范判定与音效粒子），本类只负责三件事：记住绑的是哪颗星、扣充能、管冷却。</p>
 *
 * <p><b>绑定只存身份，不存坐标</b>：文档里「身份是 UUID 不是坐标」这条同样适用于镜子。
 * NBT 里的 {@code starId + dimension} 才是查询键，传送时用注册表的 {@code byId} 拿它
 * <b>此刻</b>的坐标——星核被精准采集搬到隔壁仍是同一颗星，镜子跟着走；星核被拆掉后
 * {@code byId} 返回 null，镜子自然「失联」，不会把人送进一块空地。NBT 里的坐标只为提示显示。</p>
 *
 * <p><b>为什么绑定走 {@code use} 而不是 {@code useOn}</b>：原版「蹲下 + 手持物品」只会调用
 * 物品的 {@code use}，<b>不会</b>调用方块的 {@code use}，也不会走 {@code useOn}
 * （与 {@link StarKeyItem} 同一个坑）。这里用 {@link Player#pick} 按准星补一次射线，
 * 玩家本来就是对着星核点的，结果与原版 {@code useOn} 的命中一致。</p>
 *
 * <p><b>不蹲下时不给观星开特例</b>：对着已激活星核右键，方块自己的交互（观星 / 记录）先跑，
 * 跑完没有消费这次右键才会落到这里的 {@code use} 上传送。所以「手持镜子站在星核上右键」
 * 仍然是观星，用镜子请对着别处右键。</p>
 *
 * <p><b>蓄力</b>：右键不是立刻传送——按住右键蓄满 {@code mirror.useSeconds}（默认 1 秒）才走，
 * 提前松开就取消。时长由服务端每 tick 自己数（{@link #onUseTick}），客户端只负责按住，
 * 进度环在 {@code client/MirrorChargeHud} 里按本地 tick 预测；{@link #getUseDuration}
 * 返回一个大值，所以两端配置不一致也不会出现「客户端提前结束」。</p>
 *
 * <p><b>充能不用原版耐久</b>：最大充能层数是配置项，而 {@code maxDamage} 是编译期常量。
 * 因此层数存在 NBT 里，充能条由 {@link #isBarVisible} / {@link #getBarWidth} 自己画，
 * 补满走工作台的 {@code MirrorRechargeRecipe}（一格放一叠星尘，按数量补）。</p>
 */
public class StargazingMirrorItem extends Item {

    /** 绑定与充能所在的 NBT 子标签。 */
    private static final String TAG_MIRROR = "mirror";

    /** 绑定的星核身份（UUID 字符串）。 */
    private static final String KEY_STAR_ID = "starId";

    /** 绑定时的维度 ID（传送时以它为查询键）。 */
    private static final String KEY_DIMENSION = "dimension";

    /** 绑定时记下的坐标，**只用于提示显示**；真正传送到哪里由注册表按身份反查。 */
    private static final String KEY_POS = "pos";

    /** 当前充能层数。 */
    private static final String KEY_CHARGE = "charge";

    /** 绑定时的射线距离（格）：略宽于生存的 4.5，容得下准星在星核边缘的一点点偏差。 */
    private static final double BIND_REACH = 5.0D;

    /** 原版物品栏耐久条的满格宽度（1.20.1 的 {@code getBarWidth} 约定值）。 */
    private static final int BAR_FULL_WIDTH = 13;

    /**
     * 蓄力时长的上限（tick）。
     *
     * <p>取原版弓的 72000：客户端不会在短时间后自己结束使用，真正的判定由服务端
     * 按 {@code mirror.useSeconds} 数（见 {@link #onUseTick}）。</p>
     */
    private static final int MAX_USE_DURATION = 72000;

    /**
     * @param properties 物品属性
     */
    public StargazingMirrorItem(Properties properties) {
        super(properties);
    }

    /**
     * 右键：蹲下时绑定星核，不蹲下时用镜子传送。
     *
     * @param level  所在世界
     * @param player 右键的玩家
     * @param hand   使用的手
     * @return 始终 {@code success}（挥手反馈），真正的判定与结果由服务端决定
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // 只认主手：副手也会触发一次，两边都做会绑两次 / 传两次
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }
        if (player.isShiftKeyDown()) {
            return bindOrPass(level, player, stack);
        }
        return chargeOrPass(level, player, stack, hand);
    }

    /**
     * 蹲下 + 右键：把准星对着的已激活星核绑进这面镜子。
     *
     * @param level  所在世界
     * @param player 右键的玩家
     * @param stack  手里的镜子
     * @return 挥手反馈
     */
    private InteractionResultHolder<ItemStack> bindOrPass(Level level, Player player, ItemStack stack) {
        // 客户端只做挥手：NBT 一律由服务端写，避免两端各写一份来回覆盖
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(stack);
        }
        // 蹲下时不走 useOn，按准星补一次射线（见类注释）
        if (!(player.pick(BIND_REACH, 0.0F, false) instanceof BlockHitResult hit)) {
            alert(player, "message.starwardhearth.mirror.bind.miss");
            return InteractionResultHolder.success(stack);
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = serverLevel.getBlockState(pos);
        // 只认「已激活的星核」：未激活的星核还不在星空里，绑了也传不过去
        if (!state.is(ModBlocks.STAR_CORE.get()) || !state.getValue(StarCoreBlock.ACTIVATED)) {
            alert(player, "message.starwardhearth.mirror.bind.miss");
            return InteractionResultHolder.success(stack);
        }
        if (!(serverLevel.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            alert(player, "message.starwardhearth.mirror.bind.miss");
            return InteractionResultHolder.success(stack);
        }

        ResourceLocation dimension = serverLevel.dimension().location();
        StarRegistryData registry = StarRegistryData.get(serverLevel);
        // 注册表才是权威：方块实体有身份、但活跃索引里没有它时（旧存档尚未补登记），
        // 绑上去也只会得到一台「查不到落点」的星引，不如当场说清楚
        StarEntry entry = registry.star(dimension, pos);
        if (entry == null || !entry.id().equals(core.getStarId())) {
            alert(player, "message.starwardhearth.mirror.bind.miss");
            return InteractionResultHolder.success(stack);
        }

        UUID playerId = serverPlayer.getGameProfile().getId();
        boolean discovered = registry.hasDiscovered(playerId, entry.id());
        // 私有且未记录的星引不允许绑定：绑定成功的下一跳一定是「传不走」，早点拒绝更清楚
        if (!entry.isVisibleTo(playerId.toString(), serverPlayer.getGameProfile().getName(), discovered)) {
            alert(player, "message.starwardhearth.mirror.bind.denied");
            return InteractionResultHolder.success(stack);
        }

        bind(stack, entry.id(), dimension, pos);
        // 绑定成功才算走完「怎么回家」这一步：前面的各个失败分支都不该点亮它
        GuideService.award(serverPlayer, GuideStep.MIRROR);
        // 服务端只改了 NBT，原版不会自动把「这一格物品」重发给客户端；不广播的话 tooltip
        // 会一直显示「尚未绑定」，直到下次打开背包 / 捡东西才刷新
        player.inventoryMenu.broadcastChanges();
        player.displayClientMessage(
                Component.translatable("message.starwardhearth.mirror.bind.ok", entry.displayName()), true);
        return InteractionResultHolder.success(stack);
    }

    /**
     * 不蹲下 + 右键：**蓄力**传送（按住右键，蓄满才走）。
     *
     * <p>为什么不是「点一下就传」：右键是很轻的动作，误触一次就被送到几百格以外代价太大。
     * 蓄力时长由 {@code mirror.useSeconds} 控制（默认 1 秒，0 = 恢复点一下就传）。</p>
     *
     * <p>只有方块自己的交互没有消费这次右键时才会走到这里（见类注释），因此不需要
     * 再判断「准星是不是指着星核」。</p>
     *
     * <p><b>时长为什么放在服务端数</b>：{@link #getUseDuration} 返回一个很大的固定值，
     * 客户端不会自己提前结束使用；真正的判定在 {@link #onUseTick} 里按服务端配置做。
     * 这样客户端与服务端的配置即使不一致，也只是「按住的时间」不同，不会出现
     * 「客户端以为用完了、服务端还没到点」的错位。</p>
     *
     * @param level  所在世界
     * @param player 右键的玩家
     * @param stack  手里的镜子
     * @param hand   使用的手（进蓄力状态要它）
     * @return 进入蓄力返回 {@code consume}，否则 {@code pass}
     */
    private InteractionResultHolder<ItemStack> chargeOrPass(Level level, Player player, ItemStack stack,
                                                           InteractionHand hand) {
        // 已经在蓄力时再右键不重置进度（原版 startUsingItem 会把已用时长清零）
        if (player.isUsingItem()) {
            return InteractionResultHolder.consume(stack);
        }
        // 前置检查放在蓄力之前：否则玩家要按住一秒才被告知「没绑定 / 没充能」
        TeleportFailure failure = AstralMirrorTeleport.failureMessage(player, stack);
        if (failure != null) {
            // 只在服务端提示，避免两端各喊一遍
            if (!level.isClientSide) {
                player.displayClientMessage(failure.message(), true);
            }
            return InteractionResultHolder.pass(stack);
        }
        // 蓄力 0 秒：保留「点一下就传」的旧手感（客户端只挥手，冷却由服务端那次调用加）
        if (chargeTicks() <= 0) {
            if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
                AstralMirrorTeleport.attempt(serverPlayer, stack);
            }
            return InteractionResultHolder.success(stack);
        }
        // 进入蓄力（原版弓就是这么做：自己 startUsingItem 并返回 consume）
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /**
     * 蓄力时长上限（tick）。
     *
     * <p>取原版弓的 72000：客户端不会在短时间内自己结束使用，真正的时长由服务端在
     * {@link #onUseTick} 里按 {@code mirror.useSeconds} 数。这样两端的配置差异不会造成
     * 「一边提前结束」。玩家提前松手仍然会正常结束（{@link #releaseUsing}）。</p>
     *
     * @param stack 当前物品
     * @return 固定的长时长
     */
    @Override
    public int getUseDuration(ItemStack stack) {
        return MAX_USE_DURATION;
    }

    /**
     * 蓄力每 tick 的判定：服务端数够时长就传送；客户端只负责给冷却遮罩。
     *
     * @param level              所在世界
     * @param entity             正在使用物品的实体（玩家）
     * @param stack              手里的镜子
     * @param remainingUseDuration 剩余使用时长
     */
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int used = MAX_USE_DURATION - remainingUseDuration;
        if (used < chargeTicks()) {
            return;
        }
        if (level.isClientSide) {
            // 客户端**不自行判定「蓄满了」**：完成信号只看服务端（传送 / 提示）。
            // 本地提前加冷却或画「完成」会在延迟大、或两端 useSeconds 不同时
            // 出现「显示完成但人没传」的错位。
            return;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            // 先结束蓄力状态再传送：换维度的 Respawn 流程与 usingItem 搅在一起容易出怪状态
            player.stopUsingItem();
            AstralMirrorTeleport.attempt(serverPlayer, stack);
        }
    }

    /**
     * 提前松开右键：这一次传送取消。
     *
     * <p>这就是「蓄力」的防误触语义本身，不需要额外提示——玩家松开的那一刻已经知道自己没按满。</p>
     *
     * @param stack    手里的镜子
     * @param level    所在世界
     * @param entity   松开右键的实体
     * @param timeLeft 剩余使用时长
     */
    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        // 有意留空：蓄力未满即放弃，不传送、不扣充能、不进冷却
    }

    /**
     * 蓄力所需的 tick 数（{@code mirror.useSeconds} × 20，四舍五入）。
     *
     * <p>公开给 {@code client/MirrorChargeHud} 画进度环——环走的是**本地预测**，
     * 与服务端共享同一个公式，网卡时的误差只有一个单程延迟。</p>
     *
     * @return 0 表示不需要蓄力（不画进度环）
     */
    public static int chargeTicks() {
        return Math.max(0, (int) Math.round(Config.mirrorUseSeconds * 20.0D));
    }

    /**
     * 启动物品冷却（**只由服务端调用**）。
     *
     * <p>客户端不跟着加一份：本地冷却遮罩要靠「客户端自己猜什么时候成功」，
     * 在延迟大、或两端 {@code mirror.useSeconds} 不同时会显示「冷却已开始但人没传」。
     * 目前宁可没有遮罩，也不给一个会骗人的倒计时；将来若要遮罩，应当由服务端
     * 成功后发原版冷却包同步，而不是客户端本地补一份。</p>
     *
     * @param player 使用镜子的服务端玩家
     * @param stack  手里的镜子
     */
    public static void startCooldown(ServerPlayer player, ItemStack stack) {
        int seconds = Math.max(0, Config.mirrorCooldownSeconds);
        if (seconds > 0) {
            player.getCooldowns().addCooldown(stack.getItem(), seconds * 20);
        }
    }

    /**
     * 往动作栏发一条提示（服务端权威，客户端会在自己的屏幕上看到）。
     *
     * @param player 玩家
     * @param key    翻译键
     * @param args   翻译参数
     */
    private static void alert(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args), true);
    }

    // ======================== 悬停提示 ========================

    /**
     * 合成出成品时把**全新的**镜子充满充能。
     *
     * <p>判据是「还没有任何 {@code mirror} 子标签」：回炉配方的输出已经由
     * {@code MirrorRechargeRecipe#assemble} 写好充能，这里必须跳过，否则
     * 「1 枚星尘 → 整管充满」会把充能材料的价格打穿。</p>
     *
     * @param stack  刚取出的成品
     * @param level  所在世界
     * @param player 取出它的玩家
     */
    @Override
    public void onCraftedBy(ItemStack stack, Level level, Player player) {
        super.onCraftedBy(stack, level, player);
        if (mirrorTag(stack) == null) {
            setCharge(stack, maxCharge());
        }
    }

    /**
     * 悬停提示：绑定目标与充能层数两行。
     *
     * <p>刻意只写「是什么」，不写「为什么 / 怎么实现的」——玩法说明交给星引手记与物品描述。
     * 坐标取绑定时记下的值，只用于让玩家认出这是哪一面镜子。</p>
     *
     * @param stack   当前物品
     * @param level   所在世界（客户端手持时可能为空）
     * @param tooltip 提示文本列表
     * @param flag    提示详细程度标志
     */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        int max = maxCharge();
        int current = charge(stack);
        CompoundTag tag = mirrorTag(stack);
        if (tag == null || !tag.contains(KEY_STAR_ID) || !tag.contains(KEY_DIMENSION)) {
            tooltip.add(Component.translatable("item.starwardhearth.stargazing_mirror.bound.none")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            BlockPos pos = tag.contains(KEY_POS) ? BlockPos.of(tag.getLong(KEY_POS)) : BlockPos.ZERO;
            tooltip.add(Component.translatable("item.starwardhearth.stargazing_mirror.bound.at",
                            pos.getX(), pos.getY(), pos.getZ())
                    .withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("item.starwardhearth.stargazing_mirror.charge", current, max)
                .withStyle(ChatFormatting.GRAY));
    }

    // ======================== 充能条 ========================

    /**
     * 只有没充满时才画充能条，与弓 / 三叉戟「满状态不显示条」的习惯一致。
     *
     * @param stack 当前物品
     * @return 需要画条时返回 {@code true}
     */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return charge(stack) < maxCharge();
    }

    /**
     * 充能条的填充宽度（0 ~ 13）。
     *
     * @param stack 当前物品
     * @return 宽度
     */
    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round((float) BAR_FULL_WIDTH * charge(stack) / maxCharge());
    }

    /**
     * 充能条的颜色：从暗红（空）经橙黄到金色（满）。
     *
     * @param stack 当前物品
     * @return 0xRRGGBB 颜色
     */
    @Override
    public int getBarColor(ItemStack stack) {
        float fraction = Mth.clamp((float) charge(stack) / maxCharge(), 0.0F, 1.0F);
        return Mth.hsvToRgb(fraction / 3.0F, 1.0F, 1.0F);
    }

    // ======================== 绑定与充能的 NBT 读写 ========================

    /**
     * 取出镜子自己的 NBT 子标签（**只读**，不存在时返回 {@code null}）。
     *
     * <p>不要用 {@link CompoundTag#getCompound} 偷懒：它在键不存在时会往 NBT 里塞一个空
     * compound，于是每画一次 tooltip 就改一次物品数据（画面闪烁、同步包变多）。</p>
     *
     * @param stack 当前物品
     * @return 子标签；没有时返回 {@code null}
     */
    @Nullable
    private static CompoundTag mirrorTag(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(TAG_MIRROR, 10) ? tag.getCompound(TAG_MIRROR) : null;
    }

    /**
     * 取出（必要时创建）镜子自己的 NBT 子标签。
     *
     * @param stack 当前物品
     * @return 可写的子标签
     */
    private static CompoundTag mutableMirrorTag(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (!tag.contains(TAG_MIRROR)) {
            tag.put(TAG_MIRROR, new CompoundTag());
        }
        return tag.getCompound(TAG_MIRROR);
    }

    /**
     * 这面镜子是否已经绑定过星引。
     *
     * @param stack 当前物品
     * @return 已绑定返回 {@code true}
     */
    public static boolean isBound(ItemStack stack) {
        return boundStarId(stack) != null && boundDimension(stack) != null;
    }

    /**
     * 绑定的星核身份。
     *
     * @param stack 当前物品
     * @return 身份；未绑定（或 NBT 被写坏）时返回 {@code null}
     */
    @Nullable
    public static UUID boundStarId(ItemStack stack) {
        CompoundTag tag = mirrorTag(stack);
        if (tag == null || !tag.contains(KEY_STAR_ID)) {
            return null;
        }
        try {
            return UUID.fromString(tag.getString(KEY_STAR_ID));
        } catch (IllegalArgumentException exception) {
            // NBT 被命令改坏时当作未绑定，绝不让一条脏数据把物品永久卡死
            return null;
        }
    }

    /**
     * 绑定时所在的维度。
     *
     * @param stack 当前物品
     * @return 维度 ID；未绑定（或 NBT 被写坏）时返回 {@code null}
     */
    @Nullable
    public static ResourceLocation boundDimension(ItemStack stack) {
        CompoundTag tag = mirrorTag(stack);
        if (tag == null || !tag.contains(KEY_DIMENSION)) {
            return null;
        }
        // tryParse 在非法 ID 时返回 null（1.20.1 的 new ResourceLocation 已标记待删除且会抛异常）
        return ResourceLocation.tryParse(tag.getString(KEY_DIMENSION));
    }

    /**
     * 写入绑定信息（坐标只用于提示显示，传送时以注册表为谁）。
     *
     * @param stack     当前物品
     * @param starId    星核身份
     * @param dimension 星核所在维度
     * @param pos       星核此刻的坐标
     */
    public static void bind(ItemStack stack, UUID starId, ResourceLocation dimension, BlockPos pos) {
        CompoundTag tag = mutableMirrorTag(stack);
        tag.putString(KEY_STAR_ID, starId.toString());
        tag.putString(KEY_DIMENSION, dimension.toString());
        tag.putLong(KEY_POS, pos.asLong());
    }

    /**
     * 当前充能层数（已按上限夹取，NBT 被改成负数 / 超上限时也安全）。
     *
     * @param stack 当前物品
     * @return 0 ~ {@link #maxCharge()}
     */
    public static int charge(ItemStack stack) {
        CompoundTag tag = mirrorTag(stack);
        int raw = tag == null ? 0 : tag.getInt(KEY_CHARGE);
        return Mth.clamp(raw, 0, maxCharge());
    }

    /**
     * 写入充能层数（自动夹到 0 ~ 上限）。
     *
     * @param stack 当前物品
     * @param value 新的层数
     */
    public static void setCharge(ItemStack stack, int value) {
        mutableMirrorTag(stack).putInt(KEY_CHARGE, Mth.clamp(value, 0, maxCharge()));
    }

    /**
     * 充能上限（可配置，所以不能借原版耐久上限）。
     *
     * @return 至少为 1 的上限
     */
    public static int maxCharge() {
        return Math.max(1, Config.mirrorMaxCharge);
    }
}
