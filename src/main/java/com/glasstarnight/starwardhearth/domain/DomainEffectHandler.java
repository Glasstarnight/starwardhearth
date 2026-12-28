package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.bridge.DomainContexts;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.flavor.DomainPulse;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.flavor.effect.ItemSlotScope;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 风味带来的**领域内玩家状态**（生命恢复、夜视、移速、挖掘速度之类）的执行者。
 *
 * <p>与 {@link DomainHandler} 分工：那边管“世界规则”（免摔 / 刷怪 / 爆炸），这里管
 * “站在领域里的玩家身上要挂什么状态”。两者都从 {@link DomainIndex} 取规则快照，
 * 领域本身仍然是纯数据。</p>
 *
 * <p><b>刷新策略</b>：每 20 tick 给一次短时长效果（默认 40 tick），离开领域后不再续，
 * 效果自然过期。这样不需要维护“谁进过领域”的集合，也不会出现“领域拆了，玩家身上还挂着
 * 一个永久 buff”的脏状态。</p>
 *
 * <p><b>为什么是“所有人一律生效”</b>：作者确认风味沿用「世界规则」语义——私有星引的领域
 * 同样会给路人挂状态。服务端只有一个世界，按玩家分别判定会让“同一块地面到底加不加血”
 * 变成无法解释的事。</p>
 *
 * <p><b>效果解析有缓存</b>：数据包每秒给的都是同几个效果 ID，每次都走
 * {@code ForgeRegistries#getValue} 做字符串→对象查找是纯浪费；效果注册表在一次进程内固定，
 * 所以按 ID 缓存即可，不需要清理时机。</p>
 *
 * <p><b>每一次轮询还兼三件事</b>：进入 / 离开领域的边沿检测（{@link DomainEdgeService}）、
 * 玩家属性（{@link DomainAttributeService}）、领域内允许飞行（{@link DomainFlightService}）。
 * 「不在任何领域」的分支必须把三者都收回来，否则会留下“人已出界、buff / 飞行还在”。
 * 每秒节拍（{@code feed} → {@code applyPulse} 的固定顺序）与 {@code lethal} 流血的分支
 * 见 {@link #onPlayerTick} / {@link #applyPulse} 的方法注释。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainEffectHandler {

    /** 刷新间隔（tick）：每秒一次，与风味时长的下限共用同一个常量，避免两边漂移。 */
    private static final int REFRESH_INTERVAL_TICKS = FlavorLimits.STATUS_REFRESH_TICKS;

    /** 效果 ID → 效果对象（未注册的 ID 不缓存，下次仍会重查，但那种情况本身是数据包写错）。 */
    private static final Map<ResourceLocation, MobEffect> EFFECT_CACHE = new HashMap<>();

    /**
     * 星核身份 → 上次执行“对生物节拍”的游戏刻。
     *
     * <p>两个玩家同处一片领域时，各自都会触发一次领域循环；用这个表保证同一领域
     * 在同一个游戏刻里只处理一次，否则领域里的生物每秒会被治 / 打两次。</p>
     */
    private static final Map<UUID, Long> LIVING_PULSE_TICK = new HashMap<>();

    /** 工具类，禁止实例化。 */
    private DomainEffectHandler() {
    }

    /**
     * 按 ID 取药水效果，带进程内缓存。
     *
     * @param id 效果 ID
     * @return 效果对象；未注册时返回 {@code null}
     */
    @Nullable
    private static MobEffect effectOf(ResourceLocation id) {
        return EFFECT_CACHE.computeIfAbsent(id, ForgeRegistries.MOB_EFFECTS::getValue);
    }

    /**
     * 玩家 tick：每秒检查一次所在位置，按领域风味补状态。
     *
     * @param event 玩家 tick 事件
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        // 只在一秒的边界做判定：领域查询本身很轻，但没必要每 tick 都查
        if (player.tickCount % REFRESH_INTERVAL_TICKS != 0) {
            return;
        }
        if (!Config.domainEnabled) {
            // 总开关关闭 = 领域不再存在：飞行 / 属性 / 边界缓存一起收回来
            DomainFlightService.tick(player, false);
            DomainAttributeService.tick(player, null);
            DomainEdgeService.forget(player);
            return;
        }
        ServerLevel level = player.serverLevel();
        // 这一轮命中的领域（给“进入 / 离开”的边沿检测用），与规则查询共用同一个区块标记
        List<Domain> domains = DomainIndex.domainsAt(level, player.blockPosition());
        DomainEdgeService.tick(player, level, domains);
        DomainRules rules = DomainIndex.rulesAt(level, player.blockPosition());
        if (rules == null) {
            // 不在领域里也要走一次：把“领域飞行”与属性加成收回来（没有授权时是零开销）
            DomainFlightService.tick(player, false);
            DomainAttributeService.tick(player, null);
            return;
        }
        // 领域内不饿 / 不耗氧：没有“不下降”的钩子，每秒覆盖成数据包给的值
        if (rules.feedFood() >= 0) {
            player.getFoodData().setFoodLevel(rules.feedFood());
            player.getFoodData().setSaturation(rules.feedSaturation());
        }
        if (rules.breathAir() >= 0) {
            player.setAirSupply(rules.breathAir());
        }
        // 每秒节拍：玩家走合并后的规则。领域里**生物**的节拍由 onLevelTick 单独驱动，
        // 不要求玩家站在领域里（见 applyLivingPulse 的说明）
        applyPulse(player, rules.pulse());
        // 领域内允许飞行：进入给、离开收，状态由 DomainFlightService 统一管理（带缓降兜底）
        DomainFlightService.tick(player, rules.allowFlight());
        // 领域内的属性加成：每秒幂等重建，离开时由 tick(player, null) 摘掉
        DomainAttributeService.tick(player, rules.attributes());
        // 领域内清除指定药水效果：只清数据包点名的，不自动判断正负面
        for (ResourceLocation id : rules.clearedEffects()) {
            MobEffect cleared = effectOf(id);
            if (cleared != null) {
                player.removeEffect(cleared);
            }
        }
        for (DomainRules.PlayerEffect effect : rules.playerEffects()) {
            MobEffect mobEffect = effectOf(effect.effect());
            if (mobEffect == null) {
                // 数据包里写了一个不存在 / 已被移除的效果：静默跳过，下一次 tick 也不会报错
                continue;
            }
            // 参数依次是 (效果, 时长, 强度, ambient, visible, showIcon)：
            // visible=false 关掉药水气泡粒子——领域每秒重刷一次，粒子会一直糊在玩家身上；
            // 图标仍由 showIcon=true 保留，玩家照样能在右上角看到“是谁给的什么效果”。
            // 玩家自己喝的同类药水不会被刷成无粒子：同强度下领域只给 40 tick，比对方的剩余时长短，
            // 原版合并时不会用它覆盖对方的实例。
            player.addEffect(new MobEffectInstance(mobEffect, effect.durationTicks(),
                    effect.amplifier(), true, false, true));
        }
        // 主模组自己的领域效果处理完之后，把这一秒的内部时刻交给附属（原版事件观察不到这里）
        MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.DomainPlayerTick(
                player, DomainContexts.of(domains), DomainContexts.ruleView(rules)));
    }

    /**
     * 维度 tick：每 20 tick 驱动一次「对生物节拍」。
     *
     * <p><b>为什么不挂在玩家 tick 里</b>：那样只有玩家站在领域里时，领域内的生物才会被
     * 回血 / 流血——领域就在旁边、玩家站在外面时就会失效。这里改为按维度驱动，与玩家
     * 位置无关；未加载的区块自然没有实体可处理，AABB 查询也不会因此加载区块。</p>
     *
     * <p><b>成本</b>：每秒每个维度遍历一次该维度的领域列表（领域数量少），只对声明了
     * {@code target: "living"} 的领域做 AABB 查询；没有任何这种风味时是空循环。</p>
     *
     * @param event 维度 tick 事件
     */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.level instanceof ServerLevel level)) {
            return;
        }
        if (level.getGameTime() % REFRESH_INTERVAL_TICKS != 0) {
            return;
        }
        for (Domain domain : DomainIndex.allDomains(level)) {
            applyLivingPulse(level, domain);
            // 每个领域每秒一次的公开时机：附属可在这里驱动自己的实体/方块行为
            MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.DomainTick(
                    level, DomainContexts.of(domain)));
        }
    }

    /**
     * 执行一轮「每秒节拍」。
     *
     * <p><b>顺序是有意义的</b>：饥饿消耗度先于回血、回血先于流血、修复先于磨损——同一轮里
     * 「吃饱 + 消耗」「回血 + 流血」这类组合才有确定的净结果。调用方已经在执行前覆盖过
     * 饥饿值（{@code domain_feed}），因此这里只负责“再累一点饥饿消耗度”。</p>
     *
     * @param player 在线玩家
     * @param pulse  这一轮要做的节拍
     */
    private static void applyPulse(ServerPlayer player, DomainPulse pulse) {
        if (!pulse.hasAny()) {
            return;
        }
        if (pulse.starve() > 0.0F) {
            player.causeFoodExhaustion(pulse.starve());
        }
        if (pulse.heal() > 0) {
            player.heal(pulse.heal());
        }
        if (pulse.bleed() > 0) {
            bleedPlayer(player, pulse);
        }
        if (pulse.repair() > 0) {
            repairStacks(player, pulse.repair(), pulse.repairSlots());
        }
        if (pulse.armorWear() > 0) {
            wearStacks(player, pulse.armorWear(), pulse.armorWearSlots());
        }
        if (pulse.drainExperience() > 0) {
            // 只扣“现有”的经验点，不扣成负数；总经验为 0 时什么也不做
            int current = player.totalExperience;
            if (current > 0) {
                player.giveExperiencePoints(-Math.min(pulse.drainExperience(), current));
            }
        }
    }

    /**
     * 对玩家执行一次“领域流血”。
     *
     * <p><b>不走 {@code hurt}</b>：直接改血量，再在允许致死的场合调 {@code die(source)}。
     * {@code hurt} 会触发受击红闪、屏幕抖动、受击音效、无敌帧与一整串伤害事件，
     * 每秒一次的表现是“玩家一直在抖”。直接改血量把这些全部去掉，语义也更准确——
     * 流血是“内部损耗”，不是“被打”。</p>
     *
     * <p><b>因此它不吃任何伤害修正</b>：受伤倍率、伤害窗口、护甲、抗性都不影响它，
     * 这也顺便解决了“{@code domain_damage_floor} 把保底留血抬成必死”的组合坑——
     * 流血压根不经过那条结算链。</p>
     *
     * <p><b>死亡归因</b>：{@code lethal: true} 且这一下会扣到 0 时，用
     * {@code starwardhearth:domain_pulse}（或数据包指定的 {@code damage_type}）调
     * {@code die}，死亡消息与击杀统计仍然正常。</p>
     *
     * @param player 在线玩家
     * @param pulse  这一轮的节拍
     */
    private static void bleedPlayer(ServerPlayer player, DomainPulse pulse) {
        // 正在死亡流程里的玩家不再处理（非致死分支才会用到；致死分支由 hurt 自己判）
        if (player.isDeadOrDying()) {
            return;
        }
        float health = player.getHealth();
        if (health <= 0.0F) {
            return;
        }
        if (pulse.bleedLethal()) {
            // 允许致死：交回原版 hurt。死亡消息 / 掉落 / 击杀统计 / 战斗记录全部原生正确，
            // 代价是这一次会有受击反馈（一次性，可以接受）。
            // **不清 invulnerableTime**：被无敌帧吞掉就吞掉——流血不该变成无视无敌帧的伤害。
            player.hurt(damageSourceOf(player, pulse), pulse.bleed());
            return;
        }
        // 不可致死：直接改血量、保底留 1 点。读到的 health 与写入之间没有其它代码，
        // 且 next = health - amount 单调不增，不会把被打掉的血抬回去。
        // health < 1 时 amount 为负，直接跳过——绝不会“帮玩家回血”。
        float amount = Math.min(pulse.bleed(), health - 1.0F);
        if (amount <= 0.0F) {
            return;
        }
        player.setHealth(Math.max(0.0F, health - amount));
    }

    /**
     * 取这一轮流血使用的伤害源（只在致死时用到）。
     *
     * @param player 在线玩家
     * @param pulse  这一轮的节拍
     * @return 伤害源；{@code damage_type} 缺省时用本模组的 {@code domain_pulse}
     */
    private static DamageSource damageSourceOf(ServerPlayer player, DomainPulse pulse) {
        return pulse.bleedDamageType() == null
                ? ModDamageTypes.domainPulse(player.level())
                : ModDamageTypes.byId(player.level(), pulse.bleedDamageType());
    }

    /**
     * 对一片领域内的**非玩家**生物执行一次节拍（{@code target: "living"}）。
     *
     * <p><b>只在真有这种风味时付成本</b>：默认 {@code target: player} 时这里立刻返回，
     * 一次 AABB 查询都不做。开了之后，每个领域每秒查一次实体盒（半径 / 垂直半高就是领域几何），
     * 只处理 {@code LivingEntity}，跳过玩家——玩家由合并后的规则统一处理，避免一秒被治 / 打两次。</p>
     *
     * <p><b>由 {@code onLevelTick} 驱动</b>：与玩家位置无关，领域就在旁边、玩家站在外面时
     * 依然生效。未加载的区块没有实体可查，也不会因此加载区块。</p>
     *
     * <p><b>去重</b>：多维度同刻 tick 不同领域不会冲突；表按星核身份 + 游戏刻去重，
     * 是为了防止将来多一条调用路径时同一秒重复处理。</p>
     *
     * <p><b>生物的流血也不走 {@code hurt}</b>：直接改血量，避免受击动画与无敌帧；
     * 允许致死时调 {@code die} 拿到正常掉落。</p>
     *
     * @param level  领域所在维度
     * @param domain 领域
     */
    private static void applyLivingPulse(ServerLevel level, Domain domain) {
        DomainPulse pulse = domain.flavorRules().pulse();
        if (!pulse.healLiving() && !pulse.bleedLiving()) {
            return;
        }
        UUID starId = domain.starId();
        long now = level.getGameTime();
        Long last = LIVING_PULSE_TICK.get(starId);
        if (last != null && last == now) {
            return;
        }
        LIVING_PULSE_TICK.put(starId, now);
        // 表只随领域数量增长，偶尔清掉一分钟前的条目
        if (LIVING_PULSE_TICK.size() > 256) {
            LIVING_PULSE_TICK.entrySet().removeIf(entry -> now - entry.getValue() > 200L);
        }
        AABB box = new AABB(domain.center())
                .inflate(domain.radius(), domain.verticalRadius(), domain.radius());
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box);
        for (LivingEntity entity : entities) {
            if (entity instanceof Player) {
                continue;
            }
            if (pulse.heal() > 0 && pulse.healLiving()) {
                entity.heal(pulse.heal());
            }
            if (pulse.bleed() > 0 && pulse.bleedLiving()) {
                if (entity.isDeadOrDying()) {
                    continue;
                }
                float health = entity.getHealth();
                if (health <= 0.0F) {
                    continue;
                }
                if (pulse.bleedLethal()) {
                    // 允许致死：交回 hurt（掉落 / 死亡事件原生），被无敌帧吞掉也认
                    entity.hurt(ModDamageTypes.domainPulse(level), pulse.bleed());
                    continue;
                }
                float amount = Math.min(pulse.bleed(), health - 1.0F);
                if (amount <= 0.0F) {
                    continue;
                }
                entity.setHealth(health - amount);
            }
        }
    }

    /**
     * 每秒修复指定作用域内物品的耐久。
     *
     * <p>只改耐久值、不走损坏逻辑：修复不可能把物品“修坏”。多个槽位一次处理，
     * 改完**只广播一次**容器变化（每修一件广播一次会让背包界面连刷）。</p>
     *
     * @param player 在线玩家
     * @param amount 修复点
     * @param slots  作用域
     */
    private static void repairStacks(ServerPlayer player, int amount, Set<ItemSlotScope> slots) {
        boolean changed = false;
        for (ItemStack stack : selectStacks(player, slots)) {
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                continue;
            }
            int damage = stack.getDamageValue();
            if (damage <= 0) {
                continue;
            }
            stack.setDamageValue(Math.max(0, damage - amount));
            changed = true;
        }
        if (changed) {
            player.containerMenu.broadcastChanges();
        }
    }

    /**
     * 每秒磨损指定作用域内物品的耐久。
     *
     * <p>用 {@code setDamageValue} 而不是 {@code hurtAndBreak}：磨损**永远不把物品磨碎**，
     * 最多磨到剩 1 点耐久——领域不该悄无声息地吞掉玩家的装备。</p>
     *
     * @param player 在线玩家
     * @param amount 磨损点
     * @param slots  作用域
     */
    private static void wearStacks(ServerPlayer player, int amount, Set<ItemSlotScope> slots) {
        boolean changed = false;
        for (ItemStack stack : selectStacks(player, slots)) {
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                continue;
            }
            int next = Math.min(stack.getMaxDamage() - 1, stack.getDamageValue() + amount);
            if (next != stack.getDamageValue()) {
                stack.setDamageValue(next);
                changed = true;
            }
        }
        if (changed) {
            player.containerMenu.broadcastChanges();
        }
    }

    /**
     * 按作用域取出要处理的物品栈。
     *
     * <p><b>按身份去重</b>：主手 / 副手本身就是背包里的同一个栈，写
     * {@code ["mainhand", "inventory"]} 时不去重会把主手修两遍（数量翻倍）。
     * 用 {@link IdentityHashMap} 而不是 {@code HashSet}——两个内容相同的物品栈是**两个**
     * 不同的格子，都该被处理。</p>
     *
     * @param player 在线玩家
     * @param slots  作用域
     * @return 要处理的物品栈（保持作用域声明顺序：主手 → 副手 → 护甲 → 背包）
     */
    private static List<ItemStack> selectStacks(ServerPlayer player, Set<ItemSlotScope> slots) {
        List<ItemStack> stacks = new ArrayList<>();
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        if (slots.contains(ItemSlotScope.MAINHAND)) {
            addUnique(stacks, seen, player.getMainHandItem());
        }
        if (slots.contains(ItemSlotScope.OFFHAND)) {
            addUnique(stacks, seen, player.getOffhandItem());
        }
        if (slots.contains(ItemSlotScope.ARMOR)) {
            for (ItemStack stack : player.getArmorSlots()) {
                addUnique(stacks, seen, stack);
            }
        }
        if (slots.contains(ItemSlotScope.INVENTORY)) {
            for (ItemStack stack : player.getInventory().items) {
                addUnique(stacks, seen, stack);
            }
        }
        return stacks;
    }

    /**
     * 按身份加入列表，已经出现过的跳过。
     *
     * @param stacks 结果列表
     * @param seen   已加入的栈（身份集合）
     * @param stack  候选栈
     */
    private static void addUnique(List<ItemStack> stacks, Set<ItemStack> seen, ItemStack stack) {
        if (seen.add(stack)) {
            stacks.add(stack);
        }
    }
}
