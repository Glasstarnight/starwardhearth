package com.glasstarnight.starwardhearth.guide;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.item.ModItems;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * 引导系统的服务端唯一入口。
 *
 * <p><b>存储</b>：引导进度就是原版 advancement 的授予状态，存在玩家存档里，不另建
 * {@code SavedData}。因此"这个玩家看过哪一条引导"天然是每人一份、跨存档跟随玩家。</p>
 *
 * <p><b>反馈</b>：advancement 本身开着 {@code show_toast} 与 {@code announce_to_chat}，
 * 所以原版会弹右上角 toast、并在聊天框公告"XX 取得了进度 [标题]"；本模组只是辅助模组，
 * 玩家不会一口气做完，所以<b>不再额外发动作栏消息</b>——进度提醒交给原版的两条渠道，
 * 玩家想细看再用进度界面。</p>
 *
 * <p><b>为什么全部走代码授予</b>：原版触发器（尤其是 {@code placed_block}）在 1.20.1 的
 * JSON 解析很挑格式，一处写错会导致整条 advancement 链加载失败、而且日志里的报错指向
 * 的是"子节点加载失败"，很难看出是谁最先坏掉。统一用 {@code minecraft:impossible} +
 * {@link #award} 后，JSON 只剩展示信息，触发时机全在代码里，改玩法不用再碰数据格式。</p>
 *
 * <p><b>总开关的边界</b>：{@code guide.enabled} 关闭后 {@link #award} 一律不授予
 * （所有代码授予的步骤都不授予）；但 root 与链尾「星引遥乡」走原版
 * {@code minecraft:tick} 触发器、不经过 {@code award}，<b>关掉总开关也照样授予</b>——
 * 链尾的 toast / 聊天公告因此关不掉。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GuideService {

    /** 代码授予 advancement 时使用的判据名，必须与 JSON 里的 {@code impossible} 判据一致。 */
    private static final String CRITERION = "impossible";

    /** 根节点的判据名（root 用 {@code minecraft:tick}，这里手动补授时按这个名字走）。 */
    private static final String ROOT_CRITERION = "tick";

    /** 玩家「使用引路星传送次数」在玩家持久化数据里的键（跟着玩家存档走）。 */
    private static final String GUIDING_TELEPORTS_TAG = "starwardhearth:guiding_teleports";

    /** 「星光追随者」的门槛：使用引路星传送的次数。 */
    private static final int STAR_FOLLOWER_TELEPORTS = 100;

    /** 「丰满星阅」的门槛：同一台星核上不同风味的种类数。 */
    private static final int FULL_FLAVORS_COUNT = 6;

    /** 工具类，禁止实例化。 */
    private GuideService() {
    }

    /**
     * 授予一步引导（已授予时是空操作）。
     *
     * @param player 触发这一步的服务端玩家
     * @param step   步骤
     */
    public static void award(ServerPlayer player, GuideStep step) {
        if (!Config.guideEnabled) {
            return;
        }
        // 保证根节点先存在：advancement 的 parent 未授予时，进度树里这颗节点不会被画出来
        ensureRoot(player);
        Advancement advancement = advancementOf(player, step);
        if (advancement == null) {
            // 数据包还没加载 / 被整合包删掉了：静默跳过，不能让引导缺失拖垮主流程
            return;
        }
        // 授予即完成；toast 与聊天公告由 advancement 的 display 开关驱动，这里不再额外发消息
        player.getAdvancements().award(advancement, CRITERION);
    }

    /**
     * 按步骤取 advancement 实例。
     *
     * @param player 服务端玩家（借它拿服务器级 advancement 管理器）
     * @param step   步骤
     * @return advancement；资源包未加载或条目被删除时为 {@code null}
     */
    @Nullable
    private static Advancement advancementOf(ServerPlayer player, GuideStep step) {
        if (player.getServer() == null) {
            return null;
        }
        return player.getServer().getAdvancements().getAdvancement(step.advancementId());
    }

    /**
     * 静默补授根节点（背景节点本身不提示）。
     *
     * <p>玩家进游戏第一刻原版的 {@code tick} 触发器就会授予它，但 {@code /reload}
     * 或数据包刚改完时可能还没轮到——这里补一刀，避免子节点挂在未授予的父节点下不显示。</p>
     *
     * @param player 服务端玩家
     */
    private static void ensureRoot(ServerPlayer player) {
        if (player.getServer() == null) {
            return;
        }
        Advancement root = player.getServer().getAdvancements().getAdvancement(
                 new ResourceLocation(StarwardHearth.MOD_ID, GuideStep.PATH_PREFIX + GuideStep.ROOT_ID));
        if (root != null && !player.getAdvancements().getOrStartProgress(root).isDone()) {
            player.getAdvancements().award(root, ROOT_CRITERION);
        }
    }

    /**
     * 玩家捡起物品：第一次拿到落星尘 / 星引之钥。
     *
     * <p>用捡起事件而不是 {@code inventory_changed} 触发器，是为了让提示与授予同步发生，
     * 不依赖原版触发器的加载格式；从箱子里拿 / 命令给予不算"捡起"，语义上也合理——
     * 引导要教的是"去捡流星产物"，不是"背包里突然多了一样东西"。</p>
     *
     * @param event 物品捡起事件
     */
    @SubscribeEvent
    public static void onItemPickup(PlayerEvent.ItemPickupEvent event) {
        if (!Config.guideEnabled) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = event.getStack();
        if (stack.is(ModItems.STAR_DUST.get())) {
            award(player, GuideStep.DUST);
        }
        if (stack.is(ModItems.STAR_KEY.get())) {
            award(player, GuideStep.KEY);
        }
    }

    /**
     * 玩家放置方块：放下星核即完成"落下星核"。
     *
     * @param event 方块放置事件
     */
    @SubscribeEvent
    public static void onEntityPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!Config.guideEnabled) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // EntityPlaceEvent 在方块真正写进世界之前触发，拿不到"放置后的状态"；
        // 这里记下坐标、下一 tick 再读一次世界——既不赌 BlockSnapshot 的方法名，
        // 也天然避开"放置被别的模组取消"的情况（读不到星核就不授予）
        BlockPos pos = event.getPos().immutable();
        if (player.getServer() == null) {
            return;
        }
        player.getServer().execute(() -> {
            if (player.level().getBlockState(pos).is(ModBlocks.STAR_CORE.get())) {
                award(player, GuideStep.CORE);
            }
        });
    }

    /**
     * 一次引路星传送成功：累计该玩家的引路星传送次数，满 100 次授予「星光追随者」。
     *
     * <p>只统计真正成功的传送——{@link StarwardHearthEvents.StarTeleportCompleted} 在移动 /
     * 落地 / 表现全部结算完之后才发出，失败或被拒的传送不会触发。计数存在
     * {@code player.getPersistentData()}（跟着玩家存档走，和手记补发标记同一套）。</p>
     *
     * @param event 传送完成事件
     */
    @SubscribeEvent
    public static void onTeleportCompleted(StarwardHearthEvents.StarTeleportCompleted event) {
        if (!Config.guideEnabled) {
            return;
        }
        if (event.kind() != StarwardHearthEvents.StarTeleportCompleted.Kind.GUIDING_STAR) {
            return;
        }
        ServerPlayer player = event.player();
        CompoundTag data = player.getPersistentData();
        int count = data.getInt(GUIDING_TELEPORTS_TAG) + 1;
        data.putInt(GUIDING_TELEPORTS_TAG, count);
        if (count >= STAR_FOLLOWER_TELEPORTS) {
            award(player, GuideStep.STAR_FOLLOWER);
        }
    }

    /**
     * 一台星核的风味变化后：不同风味种类达到 6 种时，把「丰满星阅」授予它的拥有者。
     *
     * <p><b>按拥有者算</b>：哪怕这次是别人（{@code flavor.ownerOnly} 关闭时）帮它贴的风味，
     * 进度也记在星核拥有者名下；拥有者判定复用 {@code StarCoreBlockEntity#isOwnedBy}
     * （优先 UUID，旧存档退回名字）。拥有者不在线时这次不授予，等该星核再次发生风味变化时
     * 重新判定；无主星核没有可授予的对象，跳过。</p>
     *
     * @param level 星核所在的服务端维度
     * @param core  星核方块实体
     */
    public static void awardFullFlavors(ServerLevel level, StarCoreBlockEntity core) {
        if (!Config.guideEnabled || core.getFlavors().levels().size() < FULL_FLAVORS_COUNT) {
            return;
        }
        ServerPlayer owner = onlineOwner(level, core);
        if (owner != null) {
            award(owner, GuideStep.FULL_FLAVORS);
        }
    }

    /**
     * 一台星核的风味变化后：它同时拥有**所有已加载种类**的风味时，把「风味遍历者」授予它的拥有者。
     *
     * <p>“全部种类”取 {@link FlavorRegistry#all()}（数据包当前加载的风味，被 {@code disabled}
     * 覆盖掉的不算）。按拥有者算、拥有者离线跳过、无主星核跳过，口径与
     * {@link #awardFullFlavors} 一致；拥有者不在线时同样等这台星核下次风味变化再判。</p>
     *
     * @param level 星核所在的服务端维度
     * @param core  星核方块实体
     */
    public static void awardAllFlavors(ServerLevel level, StarCoreBlockEntity core) {
        if (!Config.guideEnabled) {
            return;
        }
        List<FlavorType> all = FlavorRegistry.all();
        if (all.isEmpty()) {
            return;
        }
        Set<ResourceLocation> present = core.getFlavors().levels().keySet();
        for (FlavorType flavor : all) {
            if (!present.contains(flavor.id())) {
                return;
            }
        }
        ServerPlayer owner = onlineOwner(level, core);
        if (owner != null) {
            award(owner, GuideStep.FLAVOR_TRAVERSER);
        }
    }

    /**
     * 找这台星核此刻在线的拥有者。
     *
     * <p>判定复用 {@code StarCoreBlockEntity#isOwnedBy}（优先 UUID，旧存档退回名字）；
     * 拥有者离线或无主时返回 {@code null}。</p>
     *
     * @param level 星核所在的服务端维度
     * @param core  星核方块实体
     * @return 在线拥有者；找不到时为 {@code null}
     */
    @Nullable
    private static ServerPlayer onlineOwner(ServerLevel level, StarCoreBlockEntity core) {
        for (ServerPlayer candidate : level.getServer().getPlayerList().getPlayers()) {
            if (core.isOwnedBy(candidate.getUUID().toString(), candidate.getGameProfile().getName())) {
                return candidate;
            }
        }
        return null;
    }
}
