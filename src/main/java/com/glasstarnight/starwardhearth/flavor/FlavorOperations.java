package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import com.glasstarnight.starwardhearth.guide.GuideService;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.item.FlavorCrystalItem;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.common.MinecraftForge;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 风味三种玩家操作（附加 / 取下 / 贴回）与命令改写（{@link #setFlavorLevel}）的**实现**。
 *
 * <p><b>为什么从 {@code block/StarCoreBlock} 搬出来</b>：方块类本来只该负责“交互与状态”，
 * 但风味的消耗语义、上限判定、注册表同步都长在里面，让那个类涨到九百多行；而三个操作彼此
 * 高度对称，放在一起才好对照着改。现在方块类只保留方块行为，风味业务全部收在这里。</p>
 *
 * <p><b>权限统一交给 {@link FlavorAccess}</b>：附加 / 取下 / 贴回只在开头问一次
 * {@code FlavorAccess.check}，拒绝时给动作栏提示并返回 {@code false}；命令入口不判
 * {@code ownerOnly}（权限等级已约束），但同样经 {@link FlavorAccess#auditCommand} 留痕。
 * 这样加开关、加档位都只改 {@link FlavorAccess} 一处。</p>
 *
 * <p><b>三个入口共用同一套收尾</b>：写方块实体（会重算净结果并同步客户端）→
 * {@link #syncAfterFlavorChange}（已激活的星核还要写活跃注册表 + 广播星空快照）→ 消耗物品 →
 * 音效 / 表现。任何入口漏掉其中一步，都会出现“悬停框显示对了、领域没变”或反之。</p>
 */
public final class FlavorOperations {

    /** 日志记录器：风味操作属于事件级排查信息，按项目约定用 debug。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private FlavorOperations() {
    }

    /**
     * 风味附加的**实际实现**：用给定材料栈把命中的风味附到星核上。
     *
     * <p>由 “把材料丢在星核上方” 的入口（{@code event/FlavorTossHandler}）调用：
     * 入口只负责判定“物品是不是落在了星核上”，上限判定、升级、注册表同步、音效都在这里。</p>
     *
     * <p><b>消耗语义（作者确认）</b>：每个材料让**命中的每一种风味**各升 1 级，因此一次投递的
     * 可用步数 = 材料数量；能升几步就消耗几个，升不动的步（所有命中风味都已到 {@code max_level}
     * 或种类已满）停下来、**不白吃**。所以 Ctrl+Q 丢一整组 = 一次升到上限、剩余材料留在掉落物里；
     * 全部满级时一个都不消耗、只给动作栏提示。投入星核的掉落物一律按步数消耗（创造模式也一样，
     * 物品既然丢出来了就该被吃掉，否则会留在星核上、看起来像没生效）。</p>
     *
     * @param level  星核所在的服务端维度
     * @param pos    星核坐标
     * @param player 触发的玩家（用于权限判定与上限提示）
     * @param stack  作为风味的材料栈（消耗数量 = 实际升级步数，见上）
     * @return 至少成功附加了一种风味返回 {@code true}；材料不匹配 / 全部满级 / 无权限返回 {@code false}
     */
    public static boolean applyFlavor(ServerLevel level, BlockPos pos, Player player, ItemStack stack) {
        if (!Config.flavorEnabled) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return false;
        }
        // 权限判定统一走 FlavorAccess：拒绝时它已经写过审计日志，这里只负责给玩家动作栏提示
        if (!FlavorAccess.check(core, player, FlavorAccess.Action.ATTACH).allowed()) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.flavor.not_owner"), true);
            return false;
        }
        List<FlavorType> matched = FlavorRegistry.matching(stack);
        // 事件级排查日志一律 debug（玩家每次丢材料都会触发，info 会刷屏，见日志约定）。
        // 参数在 debug 关闭时也会先求值，所以整条包进 isDebugEnabled——否则每次丢垃圾都要
        // 构造一次物品名的 Component 字符串
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("[StarwardHearth] 风味附加尝试：{} @ {}，材料 {}，命中 {} 种",
                    player.getGameProfile().getName(), pos,
                    stack.isEmpty() ? "空手" : stack.getHoverName().getString(), matched.size());
        }
        if (matched.isEmpty()) {
            // 把“已加载了哪些风味”一起打出来：0 种 = 数据包没加载；N 种 = 材料匹配不上。
            // 这段只在排查时用，先进 isDebugEnabled 短路，避免每次丢错物品都构造一遍列表
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("[StarwardHearth] 未命中任何风味：已加载 {} 种（{}）",
                        FlavorRegistry.all().size(),
                        FlavorRegistry.all().stream().map(FlavorType::id).toList());
            }
            return false;
        }
        // 先记下材料是不是共鸣粉尘：下面的 stack.shrink 会把整组用光，空了就判不出物品了
        boolean resonanceDust = stack.is(ModItems.RESONANCE_DUST.get());
        AppliedFlavors current = core.getFlavors();
        Map<ResourceLocation, Integer> before = new LinkedHashMap<>(current.levels());
        int kindCount = current.levels().size();
        int maxKinds = Config.flavorMaxKindsPerCore;
        // 批量消耗：每个物品让所有命中的风味各升 1 级，所以能消耗的步数 = 材料数量；
        // 某一步所有命中风味都已满级 / 种类已满就停下，**只消耗真正能升的那些数量**
        int maxSteps = Math.max(1, stack.getCount());
        int steps = 0;
        boolean kindLimitHit = false;
        boolean levelLimitHit = false;
        // 只记「这一次附加 / 升级了哪些风味」：表现反馈只该播这些，不能把星核上已有的
        // 其它风味的 attach 表现也一起播一遍（否则贴了自大之后，贴任何结晶都炸一声）
        Set<ResourceLocation> upgraded = new LinkedHashSet<>();
        while (steps < maxSteps) {
            boolean upgradedThisStep = false;
            for (FlavorType flavor : matched) {
                int currentLevel = current.levelOf(flavor.id());
                if (currentLevel >= flavor.maxLevel()) {
                    levelLimitHit = true;
                    continue;
                }
                boolean newKind = currentLevel == 0;
                if (newKind && maxKinds > 0 && kindCount >= maxKinds) {
                    kindLimitHit = true;
                    continue;
                }
                current = current.with(flavor.id(), currentLevel + 1);
                upgraded.add(flavor.id());
                if (newKind) {
                    kindCount++;
                }
                upgradedThisStep = true;
            }
            if (!upgradedThisStep) {
                break;
            }
            steps++;
        }
        if (steps == 0) {
            // 失败才用动作栏（成功类的反馈交给音效与悬停框，符合本模组的反馈约定）
            player.displayClientMessage(Component.translatable(kindLimitHit
                    ? "message.starwardhearth.flavor.full_kinds"
                    : "message.starwardhearth.flavor.max_level", maxKinds), true);
            return false;
        }
        core.setFlavors(current);
        syncAfterFlavorChange(level, core, pos, current);
        // 投入星核的掉落物一律消耗：创造模式的“不消耗”只针对背包，
        // 物品既然丢出来了就该被吃掉，否则掉落物会留在星核上、看起来像没生效
        stack.shrink(steps);
        LOGGER.debug("[StarwardHearth] 风味附加成功：{} @ {}，消耗 {} 个，现有 {}",
                player.getGameProfile().getName(), pos, steps, current.levels());
        playAttachFeedback(level, pos, upgradedLevels(current, upgraded));
        // 对外只读通知：写盘 / 同步 / 扣材料之后发，changes 只列本次真正变了的等级
        postFlavorChanged(level, pos, core, player, StarwardHearthEvents.FlavorChanged.Source.TOSS,
                before, current.levels());
        // 「星空回响」：只有共鸣粉尘真正投进去了（至少升了一级 / 新附了一种）才授予
        if (resonanceDust && player instanceof ServerPlayer serverPlayer) {
            GuideService.award(serverPlayer, GuideStep.STARRY_ECHO);
        }
        return true;
    }

    /**
     * 风味取下的**实际实现**：用褪星露把星核上的风味一级一级剥下来。
     *
     * <p>由 “把褪星露丢在星核上方” 的入口（{@code event/FlavorTossHandler}）调用。
     * 语义是**附加的镜像**：每个褪星露剥掉“最后附加的那种风味”的 1 级，Ctrl+Q 丢一整组
     * 会按能剥的步数连续剥（剥完最后一种会继续剥前一种），每剥 1 级弹出一枚
     * {@link FlavorCrystalItem 风味结晶}。</p>
     *
     * <p><b>为什么取“最后附加”</b>：{@link AppliedFlavors} 用 {@code LinkedHashMap} 保序，
     * 附加顺序就是迭代顺序，因此“最后附加”天然是后进先出——不需要任何界面让玩家选，
     * 也没有需要记的规则；而 Ctrl+Q 连剥就是“把整台星核一层层清回去”。</p>
     *
     * <p><b>不受 {@code flavor.enabled} 限制</b>：那是“效果是否生效”的开关，不是
     * “能不能整理数据”的开关。关掉风味玩法后玩家仍要能把星核洗干净再搬家。</p>
     *
     * @param level  星核所在的服务端维度
     * @param pos    星核坐标
     * @param player 触发的玩家（权限判定与提示用）
     * @param stack  褪星露（消耗数量 = 实际剥掉的等级数）
     * @return 至少剥掉一级返回 {@code true}；没有可取风味 / 权限不足返回 {@code false}
     */
    public static boolean detachFlavor(ServerLevel level, BlockPos pos, Player player, ItemStack stack) {
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return false;
        }
        if (!FlavorAccess.check(core, player, FlavorAccess.Action.DETACH).allowed()) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.flavor.not_owner"), true);
            return false;
        }
        AppliedFlavors current = core.getFlavors();
        Map<ResourceLocation, Integer> before = new LinkedHashMap<>(current.levels());
        if (current.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.flavor.no_flavor"), true);
            return false;
        }
        int maxSteps = Math.max(1, stack.getCount());
        int steps = 0;
        List<ResourceLocation> extracted = new ArrayList<>();
        while (steps < maxSteps) {
            ResourceLocation last = lastFlavor(current);
            if (last == null) {
                break;
            }
            // 等级归零时 with 内部会走 without，这个风味从星核上消失、顺序不影响其它风味
            current = current.with(last, current.levelOf(last) - 1);
            extracted.add(last);
            steps++;
        }
        if (steps == 0) {
            return false;
        }
        core.setFlavors(current);
        syncAfterFlavorChange(level, core, pos, current);
        // 一段褪星露剥掉几级就吃几个；整组丢时剩余材料留在掉落物里，不白吞
        stack.shrink(steps);
        for (ResourceLocation id : extracted) {
            Block.popResource(level, pos.above(), FlavorCrystalItem.create(id));
        }
        LOGGER.debug("[StarwardHearth] 风味取下成功：{} @ {}，剥掉 {} 级，剩余 {}",
                player.getGameProfile().getName(), pos, steps, current.levels());
        level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.8F, 0.9F);
        // 对外只读通知：在移除 / 音效之后发，监听者看到的是已经生效的状态
        postFlavorChanged(level, pos, core, player, StarwardHearthEvents.FlavorChanged.Source.DETACH,
                before, current.levels());
        return true;
    }

    /**
     * 把一枚风味结晶贴回星核：该风味 +1 级/枚，直到它自己的 {@code max_level} 或材料用完。
     *
     * <p>与 {@link #applyFlavor} 一样受 {@code flavor.maxKindsPerCore} 限制（新种类时），
     * 但**不受 {@code flavor.enabled} 限制**——理由同 {@link #detachFlavor}：结晶是数据搬运，
     * 不是“重新引入玩法效果”。</p>
     *
     * <p>结晶里的风味已被数据包删除（{@code /reload} 后换了定义）时拒绝并保留物品，
     * 不会把玩家的结晶吞掉却什么都没发生。</p>
     *
     * @param level  星核所在的服务端维度
     * @param pos    星核坐标
     * @param player 触发的玩家（权限判定与提示用）
     * @param stack  风味结晶（消耗数量 = 实际升的等级数）
     * @return 至少升了一级返回 {@code true}
     */
    public static boolean applyCrystal(ServerLevel level, BlockPos pos, Player player, ItemStack stack) {
        ResourceLocation id = FlavorCrystalItem.flavorOf(stack);
        if (id == null) {
            // 创造栏里的空白结晶（没有风味 ID）贴不回去，给一句说明，别让它看起来像坏了
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.flavor.crystal_empty"), true);
            return false;
        }
        FlavorType type = FlavorRegistry.byId(id);
        if (type == null) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.flavor.unknown", id.toString()), true);
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return false;
        }
        if (!FlavorAccess.check(core, player, FlavorAccess.Action.CRYSTAL).allowed()) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.flavor.not_owner"), true);
            return false;
        }
        AppliedFlavors current = core.getFlavors();
        Map<ResourceLocation, Integer> before = new LinkedHashMap<>(current.levels());
        int currentLevel = current.levelOf(id);
        // 只有“新增一种风味”才检查种类上限；已经挂着的风味继续升级不受它约束
        int maxKinds = Config.flavorMaxKindsPerCore;
        if (currentLevel == 0 && maxKinds > 0 && current.levels().size() >= maxKinds) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.flavor.full_kinds", maxKinds), true);
            return false;
        }
        int maxSteps = Math.max(1, stack.getCount());
        int maxLevel = type.maxLevel();
        int steps = 0;
        while (steps < maxSteps && current.levelOf(id) < maxLevel) {
            current = current.with(id, current.levelOf(id) + 1);
            steps++;
        }
        if (steps == 0) {
            player.displayClientMessage(Component.translatable("message.starwardhearth.flavor.max_level"), true);
            return false;
        }
        core.setFlavors(current);
        syncAfterFlavorChange(level, core, pos, current);
        stack.shrink(steps);
        LOGGER.debug("[StarwardHearth] 风味结晶贴回：{} @ {}，{} 级，现有 {}",
                player.getGameProfile().getName(), pos, steps, current.levels());
        playAttachFeedback(level, pos, Map.of(id, current.levelOf(id)));
        // 对外只读通知：贴回成功后再发，changes 只包含这一个风味
        postFlavorChanged(level, pos, core, player, StarwardHearthEvents.FlavorChanged.Source.CRYSTAL,
                before, current.levels());
        return true;
    }

    /**
     * 把「本次升级的风味 ID」换算成「ID → 新等级」，供表现反馈只看这一批。
     *
     * @param current  附加后的完整集合
     * @param upgraded 本次被附加 / 升级的风味 ID
     * @return 只含本次风味的等级表
     */
    private static Map<ResourceLocation, Integer> upgradedLevels(AppliedFlavors current,
                                                                 Set<ResourceLocation> upgraded) {
        Map<ResourceLocation, Integer> levels = new LinkedHashMap<>();
        for (ResourceLocation id : upgraded) {
            levels.put(id, current.levelOf(id));
        }
        return levels;
    }

    /**
     * 附加成功后的表现反馈：风味自带 {@code attach} 表现就播它，否则播兜底的紫水晶。
     *
     * <p><b>为什么抽成一个方法</b>：附加有两条玩家链路——丢材料（{@link #applyFlavor}）与
     * 贴回结晶（{@link #applyCrystal}）。2026-12-12 之前只有材料那条接了
     * {@code FlavorPresentation.play}，所以用结晶贴回时永远只听到固定的紫水晶，
     * 风味自己的粒子 / 音效一次都不播。两条链路各写一份就会重演，这里收成唯一入口。</p>
     *
     * <p>兜底音效会**让位**：它和风味音效同位置、同音色族，两个叠在一起时玩家往往只听到
     * 固定的那一声，误以为风味音效没生效。</p>
     *
     * @param level   星核所在的服务端维度
     * @param pos     星核坐标
     * @param attached 本次附加 / 升级的风味（ID → 新等级）；**只含这一批**，
     *                 星核上已有的其它风味不参与——它们不是这一次操作的对象
     */
    private static void playAttachFeedback(ServerLevel level, BlockPos pos,
                                           Map<ResourceLocation, Integer> attached) {
        StarStats stats = StarStats.of(attached);
        if (!FlavorPresentation.hasPresentation(stats, PresentationTrigger.ATTACH)) {
            level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
        }
        FlavorPresentation.play(level, pos, stats, PresentationTrigger.ATTACH);
    }

    /**
     * 直接设定某种风味的等级（{@code /starwardhearth flavor attach|detach} 用；{@code 0} = 移除）。
     *
     * <p>这是“丢材料 / 丢褪星露 / 丢结晶”三条玩家链路之外的**管理员入口**：命令不走掉落物
     * 追踪，直接改数据，但仍然复用同一套同步（写活跃注册表 + 重算净结果 + 广播星空快照），
     * 所以命令改出来的结果与玩家亲手操作完全等价。</p>
     *
     * <p>不校验 {@code flavor.enabled} 与 {@code flavor.ownerOnly}：命令执行者已经受权限
     * 等级约束，而这两个开关是玩法开关、不是数据编辑开关（与取下 / 贴回同理）。
     * 传入数据包已删除的风味且 {@code targetLevel = 0} 时允许执行——那正是清理脏数据的用途。</p>
     *
     * @param level       星核所在的服务端维度
     * @param pos         星核坐标
     * @param id          风味 ID
     * @param targetLevel 目标等级；{@code 0} 表示移除
     * @return 设定后的等级；目标不是星核时返回 {@code -1}，要附加未注册风味时返回 {@code -2}
     */
    public static int setFlavorLevel(ServerLevel level, BlockPos pos, ResourceLocation id, int targetLevel) {
        if (!(level.getBlockEntity(pos) instanceof StarCoreBlockEntity core)) {
            return -1;
        }
        AppliedFlavors current = core.getFlavors();
        Map<ResourceLocation, Integer> before = new LinkedHashMap<>(current.levels());
        int currentLevel = current.levelOf(id);
        FlavorType flavor = FlavorRegistry.byId(id);
        // 只有“往上加”才需要定义（要知道单种风味的等级上限）；往下减 / 移除对
        // 数据包已删除的风味同样允许——那正是 validate 报出来的脏数据的清理入口
        if (targetLevel > currentLevel && flavor == null) {
            return -2;
        }
        int clamped = Math.max(0, Math.min(FlavorLimits.MAX_LEVEL, targetLevel));
        if (flavor != null) {
            // 单种风味的等级上限写在自己的 JSON 里，命令不能绕过它
            clamped = Math.min(clamped, flavor.maxLevel());
        }
        if (currentLevel == clamped) {
            // 等级没变就不写：避免每次命令都触发一次注册表 revision++ 与领域索引重建
            return clamped;
        }
        AppliedFlavors updated = clamped <= 0 ? current.without(id) : current.with(id, clamped);
        core.setFlavors(updated);
        syncAfterFlavorChange(level, core, pos, updated);
        // 对外只读通知：命令入口没有具体玩家，actor 传 null
        postFlavorChanged(level, pos, core, null, StarwardHearthEvents.FlavorChanged.Source.COMMAND,
                before, updated.levels());
        return clamped;
    }

    /**
     * 对外发出「风味发生变化」只读事件：比较操作前后的等级表，只列出真正变了的条目。
     *
     * <p>放在内部而不是直接写进事件构造：四条玩家 / 命令链路共用同一份 diff 与发事件时机，
     * 顺序按“变化后的顺序在前，被移除的条目补在后面”，保证监听者看到稳定的列表。</p>
     *
     * @param level  星核所在维度
     * @param pos    星核坐标
     * @param core   星核方块实体（用于取当前身份）
     * @param actor  操作玩家；命令入口为 {@code null}
     * @param source 变化来源
     * @param before 操作前的风味等级表
     * @param after  操作后的风味等级表
     */
    private static void postFlavorChanged(ServerLevel level, BlockPos pos, StarCoreBlockEntity core,
                                          @Nullable Player actor,
                                          StarwardHearthEvents.FlavorChanged.Source source,
                                          Map<ResourceLocation, Integer> before,
                                          Map<ResourceLocation, Integer> after) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        ids.addAll(after.keySet());
        ids.addAll(before.keySet());
        List<StarwardHearthEvents.FlavorChanged.Change> changes = new ArrayList<>();
        for (ResourceLocation id : ids) {
            int oldLevel = before.getOrDefault(id, 0);
            int newLevel = after.getOrDefault(id, 0);
            if (oldLevel != newLevel) {
                changes.add(new StarwardHearthEvents.FlavorChanged.Change(id, oldLevel, newLevel));
            }
        }
        if (changes.isEmpty()) {
            return;
        }
        MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.FlavorChanged(
                level.dimension().location(), pos, core.getStarId(), actor, source, changes));
        // 「丰满星阅」：同一台星核同时挂着 6 种不同风味时，按拥有者授予
        // （不在这里判“谁贴的”——别的玩家帮忙贴也算，拥有者是星核主人）
        GuideService.awardFullFlavors(level, core);
        // 「风味遍历者」：同一台星核同时拥有数据包加载的全部风味种类时，按拥有者授予
        GuideService.awardAllFlavors(level, core);
    }

    /**
     * 风味变化后的同步：把新风味写进活跃注册表并重发星空快照。
     *
     * <p>已激活的星核必须走这里——风味决定领域半径 / 规则 / 玩家状态，而领域索引
     * 刻意不加载区块，只能从注册表派生；未激活的星核还没登记，等激活时自然带过去。
     * 三个玩家入口（附加 / 取下 / 贴回）与命令改写共用这一份，避免漏掉其中一步。</p>
     *
     * @param level   星核所在的服务端维度
     * @param core    星核方块实体
     * @param pos     星核坐标
     * @param flavors 变化后的风味集合
     */
    private static void syncAfterFlavorChange(ServerLevel level, StarCoreBlockEntity core, BlockPos pos,
                                              AppliedFlavors flavors) {
        if (core.isActivated() && core.getStarId() != null) {
            StarRegistryData.get(level).setFlavors(level, pos, flavors.levels());
            // 风味跟着星空快照走：悬停框从客户端星空缓存读，变化后必须重发一次
            ModNetwork.sync(level);
        }
    }

    /**
     * 取当前风味集合里**最后附加**的那种风味（{@code LinkedHashMap} 迭代顺序即附加顺序）。
     *
     * @param flavors 当前风味集合
     * @return 最后附加的风味 ID；集合为空时返回 {@code null}
     */
    @Nullable
    private static ResourceLocation lastFlavor(AppliedFlavors flavors) {
        ResourceLocation last = null;
        for (ResourceLocation id : flavors.levels().keySet()) {
            last = id;
        }
        return last;
    }
}
