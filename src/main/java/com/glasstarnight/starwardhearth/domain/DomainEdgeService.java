package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.bridge.DomainContexts;
import com.glasstarnight.starwardhearth.flavor.DomainGate;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.flavor.FlavorPresentation;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 「进入 / 离开领域」的**边沿检测**与代价执行。
 *
 * <p><b>为什么可以每秒只查一次</b>：{@code DomainEffectHandler} 本来就每 20 tick 对每个在线
 * 玩家查一次所在领域，这里复用同一个节拍，比较「这一轮命中的领域集合」与「上一轮」的差集：
 * 新出现的 = 进入，消失的 = 离开。不新增任何 tick 扫描，代价是边界判定最多有 1 秒延迟。</p>
 *
 * <p><b>四个容易踩的点</b>：</p>
 * <ul>
 *     <li>第一次计算（登录 / 换维度 / 重生 / 刚进世界）**只播表现、不收费**——
 *         否则落点恰好在领域里、或刚重生就被扣一笔，玩家根本看不出原因；</li>
 *     <li>**「不在任何领域」也要留一条空记录**：它同时是「已经初始化过」的标记。删掉空记录后，
 *         「走出领域再走回来」会被误判成首次出现，进入收费永远不触发（离开收费不受影响，
 *         所以症状很像“只收出门费”）；</li>
 *     <li>换维度与死亡重生必须**清掉缓存**：不清的话下一轮会把整片星空当成“同时离开”，
 *         一次性播一堆 LEAVE 并扣钱；</li>
 *     <li>离开时用的领域来自**上一轮的缓存**（那里有它的规则），不能只用当前列表——
 *         玩家已经走出去了，当前列表里当然没有它。</li>
 * </ul>
 *
 * <p>表现走 {@link FlavorPresentation}（粒子 / 音效，纯服务端一次性）；代价读
 * {@link DomainGate}（进入收费 / 离开惩罚）。两者都是「领域自己的规则」，因此用单个
 * {@link Domain} 的规则，而不是多领域合并后的快照。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainEdgeService {

    /** 玩家 UUID → 上一秒所在的领域（星核身份 → 领域）。 */
    private static final Map<UUID, Map<UUID, Domain>> INSIDE = new LinkedHashMap<>();

    /**
     * 玩家 UUID → 上次收进入代价的游戏刻（去抖用）。
     *
     * <p><b>为什么需要</b>：边沿检测是每秒采样一次。玩家在领域边缘来回走、或领域的垂直范围
     * 很薄（几何风味把垂直半高压得很低）时，每秒可能判定一次「出去 / 进来」；不去抖的话
     * 第一次进入扣完经验、第二次进入就「付不起」，直接被扣光饥饿 + 失明。</p>
     */
    private static final Map<UUID, Long> LAST_ENTRY_CHARGE = new LinkedHashMap<>();

    /** 玩家 UUID → 上次施加离开惩罚的游戏刻（与进入同样去抖）。 */
    private static final Map<UUID, Long> LAST_LEAVE_CHARGE = new LinkedHashMap<>();

    /** 进出收费的去抖窗口（tick）：2 秒。正常进出远慢于这个间隔，不会误伤。 */
    private static final int CHARGE_COOLDOWN_TICKS = 40;

    /** 付不起门票时的失明时长（tick）：3 秒，够提醒玩家硬闯了、又不至于烦人。 */
    private static final int BROKE_BLINDNESS_TICKS = 60;

    /** 工具类，禁止实例化。 */
    private DomainEdgeService() {
    }

    /**
     * 只清缓存、不播任何表现（领域总开关关闭时用）。
     *
     * @param player 在线玩家
     */
    public static void forget(ServerPlayer player) {
        clearPlayer(player.getGameProfile().getId());
    }

    /**
     * 每秒比较一次玩家所在的领域集合，处理跨越边界的事件。
     *
     * @param player  在线玩家
     * @param level   玩家所在服务端维度
     * @param domains 这一轮命中的领域列表（可能为空）
     */
    public static void tick(ServerPlayer player, ServerLevel level, List<Domain> domains) {
        UUID id = player.getGameProfile().getId();
        Map<UUID, Domain> previous = INSIDE.get(id);
        boolean firstTime = previous == null;
        if (previous == null) {
            previous = Map.of();
        }
        Map<UUID, Domain> current = new LinkedHashMap<>();
        for (Domain domain : domains) {
            current.put(domain.starId(), domain);
        }
        // 进入：先把这一轮新进入的领域代价合并，再收一次。
        // 逐领域收会在重叠领域出现「第一份扣完经验、第二份必然付不起 → 清空饥饿 + 失明」的
        // 中间状态；合并后只做一次「够不够」的判断，与 DomainGate.combine 的累加语义一致。
        DomainGate entryGate = null;
        for (Domain domain : current.values()) {
            if (previous.containsKey(domain.starId())) {
                continue;
            }
            if (!firstTime) {
                // 首次采样只做初始化，不算“进入”（否则登录时站在领域里会被误报一次）
                MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.DomainEnter(
                        player, DomainContexts.of(domain)));
            }
            FlavorPresentation.play(level, domain.center(), domain.flavorStats(),
                    PresentationTrigger.ENTER);
            entryGate = entryGate == null ? domain.flavorRules().gate()
                    : DomainGate.combine(entryGate, domain.flavorRules().gate());
        }
        // 去抖：玩家在领域边缘来回走 / 垂直范围很薄时，每秒采样会反复判定进出。
        // 不收抖的话第一次扣完经验、第二次就「付不起」被扣光并失明——这是真实踩过的坑。
        if (!firstTime && entryGate != null
                && cooldownReady(LAST_ENTRY_CHARGE, id, level.getGameTime())) {
            chargeEntry(player, entryGate);
        }
        // 离开：上一轮在、这一轮不在的那几颗星的领域（用上一轮的规则，那里才有它的代价）
        DomainGate leaveGate = null;
        for (Domain domain : previous.values()) {
            if (current.containsKey(domain.starId())) {
                continue;
            }
            if (!firstTime) {
                // 用上一轮缓存的领域：玩家已经走出去，当前列表里没有它
                MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.DomainLeave(
                        player, DomainContexts.of(domain)));
            }
            FlavorPresentation.play(level, domain.center(), domain.flavorStats(),
                    PresentationTrigger.LEAVE);
            leaveGate = leaveGate == null ? domain.flavorRules().gate()
                    : DomainGate.combine(leaveGate, domain.flavorRules().gate());
        }
        if (!firstTime && leaveGate != null
                && cooldownReady(LAST_LEAVE_CHARGE, id, level.getGameTime())) {
            chargeLeave(player, leaveGate);
        }
        // 空集合也必须保留：它是「这名玩家已经做过一次首次计算」的标记。
        // 以前在 current 为空时 remove，导致「走出领域 → 再走回来」时 previous == null、
        // firstTime 又变回 true，进入收费被整段跳过（离开收费却正常，看起来就像“只收出门费”）。
        INSIDE.put(id, current);
    }

    /**
     * 判断这次收费是否已经过了去抖窗口；过了就记下当前游戏刻。
     *
     * <p>窗口内重复的「进入 / 离开」只播表现、不再收费或惩罚。正常进出远慢于 2 秒，
     * 能挡住的只有边界抖动与领域垂直范围极薄时的每秒误判。</p>
     *
     * @param last 玩家 → 上次收费刻
     * @param id   玩家 UUID
     * @param now  当前游戏刻
     * @return 可以收费返回 {@code true}
     */
    private static boolean cooldownReady(Map<UUID, Long> last, UUID id, long now) {
        Long previous = last.get(id);
        if (previous != null && now - previous < CHARGE_COOLDOWN_TICKS) {
            return false;
        }
        last.put(id, now);
        return true;
    }

    /**
     * 清掉一名玩家的全部边沿缓存（领域集合 + 两个去抖时刻）。
     *
     * <p>统一走这里，避免以后再加缓存时漏清某个清理点。</p>
     *
     * @param id 玩家 UUID
     */
    private static void clearPlayer(UUID id) {
        INSIDE.remove(id);
        LAST_ENTRY_CHARGE.remove(id);
        LAST_LEAVE_CHARGE.remove(id);
    }

    /**
     * 收取进入领域的代价。
     *
     * <p><b>付不起不拒绝进入</b>：拒绝进入需要在边界上把玩家推回去，会在门口反复触发。
     * 这里的做法是**逐项扣**——够的项按声明扣，不够的项扣光（经验 / 饥饿），物品不够就不动；
     * 只要有一项不够，额外给 {@link #BROKE_BLINDNESS_TICKS}（3 秒）失明。这样「只差 1 级经验」
     * 不会把满饥饿一起清零。</p>
     *
     * @param player 在线玩家
     * @param gate   领域代价
     */
    private static void chargeEntry(ServerPlayer player, DomainGate gate) {
        if (!gate.hasEntryToll()) {
            return;
        }
        boolean broke = false;
        // 经验：够就按声明扣，不够就扣光
        if (gate.entryExperience() > 0) {
            int levels = player.experienceLevel;
            if (levels >= gate.entryExperience()) {
                player.giveExperienceLevels(-gate.entryExperience());
            } else {
                broke = true;
                player.giveExperienceLevels(-levels);
            }
        }
        // 饥饿：够就按声明扣，不够就扣光
        if (gate.entryHunger() > 0) {
            int food = player.getFoodData().getFoodLevel();
            if (food >= gate.entryHunger()) {
                player.getFoodData().setFoodLevel(food - gate.entryHunger());
            } else {
                broke = true;
                player.getFoodData().setFoodLevel(0);
            }
        }
        // 物品：够就扣，不够就不动（不吞玩家最后的家当）
        if (gate.entryItem() != null && gate.entryCount() > 0) {
            Item item = ForgeRegistries.ITEMS.getValue(gate.entryItem());
            if (item != null) {
                ItemStack wanted = new ItemStack(item, gate.entryCount());
                if (countItems(player, wanted) >= gate.entryCount()) {
                    consumeItems(player, wanted, gate.entryCount());
                    player.containerMenu.broadcastChanges();
                } else {
                    broke = true;
                }
            }
        }
        if (broke) {
            // 付不起的反馈只有失明：动作栏提示已按作者要求删掉，代价本身已经能从数值变化看出来
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                    BROKE_BLINDNESS_TICKS, 0, false, false, true));
        }
        // 进入效果：不参与「付不起」的判定——付不起照样给，它表达的是「入场的代价」而不是费用
        if (gate.entryEffect() != null) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(gate.entryEffect());
            if (effect != null) {
                player.addEffect(new MobEffectInstance(effect, gate.entryEffectTicks(),
                        0, false, true, true));
            }
        }
    }

    /**
     * 施加离开领域的惩罚：一个药水效果 + 可选的扣经验。
     *
     * @param player 在线玩家
     * @param gate   领域代价
     */
    private static void chargeLeave(ServerPlayer player, DomainGate gate) {
        if (!gate.hasLeavePenalty()) {
            return;
        }
        // 效果是列表：领域重叠时两条惩罚都施加（同效果已在 DomainGate 里合并成最长时长）
        for (DomainGate.LeaveEffect leave : gate.leaveEffects()) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(leave.effect());
            if (effect == null) {
                continue;
            }
            // visible=true：这是“你被这片领地咬了”的反馈，值得让玩家看见气泡
            // 下限与解析器共用同一个常量：DomainGate 允许 0，这里兜住“短到看不见”的写法
            player.addEffect(new MobEffectInstance(effect,
                    Math.max(FlavorLimits.MIN_LEAVE_EFFECT_TICKS, leave.durationTicks()),
                    0, false, true, true));
        }
        if (gate.leaveExperience() > 0) {
            player.giveExperienceLevels(-Math.min(player.experienceLevel, gate.leaveExperience()));
        }
    }

    /**
     * 数一数玩家背包里有多少件指定物品。
     *
     * @param player 在线玩家
     * @param wanted 目标物品（只比类型与 NBT，不比数量）
     * @return 总数量
     */
    private static int countItems(ServerPlayer player, ItemStack wanted) {
        int total = 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && ItemStack.isSameItemSameTags(stack, wanted)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * 从背包里扣掉指定数量的物品（调用方已确认数量足够）。
     *
     * @param player 在线玩家
     * @param wanted 目标物品
     * @param count  要扣的数量
     */
    private static void consumeItems(ServerPlayer player, ItemStack wanted, int count) {
        int remaining = count;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !ItemStack.isSameItemSameTags(stack, wanted)) {
                continue;
            }
            int take = Math.min(remaining, stack.getCount());
            stack.shrink(take);
            remaining -= take;
        }
    }

    /**
     * 玩家退出：清掉他的边界缓存。
     *
     * @param event 玩家退出事件
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getGameProfile().getId());
    }

    /**
     * 换维度：清掉缓存，避免下一轮把整片旧星空当成“同时离开”。
     *
     * @param event 换维度事件
     */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        clearPlayer(event.getEntity().getGameProfile().getId());
    }

    /**
     * 死亡重生：新旧实体各清一次，避免重生后被误判成“从领域走进来”。
     *
     * @param event 克隆（重生）事件
     */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        clearPlayer(event.getOriginal().getGameProfile().getId());
        clearPlayer(event.getEntity().getGameProfile().getId());
    }

    /**
     * 服务器停止时清空（避免下一个存档沿用旧 UUID）。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        INSIDE.clear();
        LAST_ENTRY_CHARGE.clear();
        LAST_LEAVE_CHARGE.clear();
    }
}
