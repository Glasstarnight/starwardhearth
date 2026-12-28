package com.glasstarnight.starwardhearth.event;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.flavor.FlavorOperations;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 风味操作（附加 / 取下 / 贴回）的**唯一入口**：把东西**丢到星核上方**，物品落到星核顶面时再判定。
 *
 * <p>三种物品走同一条落地判定，只是落地后执行的操作不同：</p>
 * <ul>
 *     <li>风味材料 → {@link FlavorOperations#applyFlavor}：附加 / 升级；</li>
 *     <li>褪星露 → {@link FlavorOperations#detachFlavor}：取下最后附加的一级风味；</li>
 *     <li>风味结晶 → {@link FlavorOperations#applyCrystal}：贴回一级风味。</li>
 * </ul>
 *
 * <p>为什么不是“拦截丢弃动作”：丢弃是一个瞬时动作，物品可能还在半空、可能落偏，
 * 在那一刻就判定并取消，玩家看到的是“东西凭空没了”。这里改成**只登记、不拦截**：
 * 物品照常落地，之后每 tick 检查它是否已经落在星核上方（物品所在格或其正下方一格是星核），
 * 是才消耗、才执行。落偏了就当普通掉落物留着。</p>
 *
 * <p>消耗按“能走多少步”算：每个物品让命中的**每种**风味各升 1 级（或让最后附加的风味
 * 或结晶指定的风味升 / 降 1 级），所以整组丢（Ctrl+Q）会一次走到上限、只吃真正走成功的
 * 那几个；剩余材料留在星核上，不会把玩家的整组材料一起吞掉。</p>
 *
 * <p>上限判定 / 升级 / 注册表同步 / 音效全部复用 {@link com.glasstarnight.starwardhearth.flavor.FlavorOperations}
 * 的三个静态入口，与右键入口（已删除）不会出现两套规则。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlavorTossHandler {

    /**
     * 正在被追踪的掉落物：物品实体 UUID → （实体 + 丢出它的玩家）。
     *
     * <p>只在服务端主线程读写（丢弃事件与维度 tick 都在主线程），因此用普通 {@link HashMap}。
     * 物品被捡起 / 消失 / 落地落偏 / 玩家下线时移除，不会长期挂着。</p>
     */
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    /** 追踪超时（tick）：物品 10 秒内一直没有经过星核上方就放弃，避免异常物品长期占表。 */
    private static final long MAX_AGE_TICKS = 200L;

    /** 工具类，禁止实例化。 */
    private FlavorTossHandler() {
    }

    /**
     * 玩家丢出物品：只登记候选，**不取消事件**，让物品正常掉落。
     *
     * <p>三种候选共用同一条“落到星核上方才生效”的判定：</p>
     * <ul>
     *     <li>{@link Kind#MATERIAL}——风味材料，附加 / 升级；</li>
     *     <li>{@link Kind#SOLVENT}——褪星露，取下风味；</li>
     *     <li>{@link Kind#CRYSTAL}——风味结晶，贴回风味。</li>
     * </ul>
     *
     * <p>洗剂与结晶**不受 {@code flavor.enabled} 限制**：总开关管的是“风味是否产生效果”，
     * 而取下 / 贴回是整理星核数据，关掉玩法后玩家仍然要能把星核洗干净再搬家。</p>
     *
     * @param event 物品丢弃事件
     */
    @SubscribeEvent
    public static void onItemToss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        ItemEntity entity = event.getEntity();
        ItemStack stack = entity.getItem();
        if (stack.isEmpty()) {
            return;
        }
        if (stack.is(ModItems.FLAVOR_DEW.get())) {
            PENDING.put(entity.getUUID(),
                    new Pending(entity, player, player.serverLevel().getGameTime(), Kind.SOLVENT));
            return;
        }
        if (stack.is(ModItems.FLAVOR_CRYSTAL.get())) {
            PENDING.put(entity.getUUID(),
                    new Pending(entity, player, player.serverLevel().getGameTime(), Kind.CRYSTAL));
            return;
        }
        if (!Config.flavorEnabled) {
            return;
        }
        List<FlavorType> matched = FlavorRegistry.matching(stack);
        if (matched.isEmpty()) {
            return;
        }
        PENDING.put(entity.getUUID(),
                new Pending(entity, player, player.serverLevel().getGameTime(), Kind.MATERIAL));
    }

    /**
     * 服务器每 tick：遍历所有维度，检查被追踪的物品是否到了星核上方。
     *
     * <p>用 {@code ServerTickEvent} 而不是 {@code LevelTickEvent}：后者在某些加载顺序 /
     * 维度对象替换后不保证每个维度都派发，追踪表就会一直没人处理（表现正是“事件与材料都正常，
     * 但永远等不到落地判定”）。服务器 tick 一定在跑，这里对每个维度各处理一遍。</p>
     *
     * @param event 服务器 tick 事件
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (PENDING.isEmpty()) {
            return;
        }
        for (ServerLevel level : event.getServer().getAllLevels()) {
            processLevel(level);
        }
    }

    /**
     * 处理某个维度里的追踪物品。
     *
     * <p>判定条件：物品所在格或正下方一格是星核（落在顶面，或下落途中经过星核上方）。
     * <b>不要求已经落地</b>：玩家站在星核上丢时，物品落地后可能很快被自己捡回去，
     * “落地后再判定”会错过；落地后仍不在星核上就当普通掉落物，停止追踪。</p>
     *
     * @param level 要处理的维度
     */
    private static void processLevel(ServerLevel level) {
        Iterator<Map.Entry<UUID, Pending>> iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            Pending pending = iterator.next().getValue();
            ItemEntity entity = pending.entity();
            // 被捡起 / 消失：从表里移除（属于任何维度的物品都该清）
            if (entity.isRemoved()) {
                iterator.remove();
                continue;
            }
            // 不属于当前维度：留给它所在的维度处理，**不能移除**
            if (entity.level() != level) {
                continue;
            }
            // 超时保护：物品一直没经过星核上方（被水流 / 活塞推走）就放弃
            if (level.getGameTime() - pending.createdAt() > MAX_AGE_TICKS) {
                iterator.remove();
                continue;
            }
            BlockPos corePos = findCoreAt(level, entity.blockPosition());
            if (corePos == null) {
                // 还没到星核上方：继续等（下落途中可能经过）；
                // 一旦落地还不在星核上方，就当普通掉落物，停止追踪
                if (entity.onGround()) {
                    iterator.remove();
                }
                continue;
            }
            // 命中星核上方：可能是落在顶面，也可能是下落途中经过——立刻判定
            boolean applied = switch (pending.kind()) {
                case SOLVENT -> FlavorOperations.detachFlavor(level, corePos, pending.player(), entity.getItem());
                case CRYSTAL -> FlavorOperations.applyCrystal(level, corePos, pending.player(), entity.getItem());
                case MATERIAL -> FlavorOperations.applyFlavor(level, corePos, pending.player(), entity.getItem());
            };
            if (applied && entity.getItem().isEmpty()) {
                // 附加 / 取下 / 贴回都按“实际步数”扣掉数量；整组丢时剩余材料留在星核上，
                // 空了才清掉掉落物实体，避免把玩家的整组材料一起吞掉
                entity.discard();
            }
            // 成功或被拒（满级 / 种类满 / 没有可取风味）都停止追踪：物品留在星核上即可
            iterator.remove();
        }
    }

    /**
     * 玩家下线：丢掉他名下还没落地的追踪项，避免一直持有已断开的玩家对象。
     *
     * @param event 玩家登出事件
     */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PENDING.values().removeIf(pending -> pending.player() == player);
        }
    }

    /**
     * 服务器停止：清空追踪表（单人游戏换存档时静态表不该留着上个世界的物品）。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
    }

    /**
     * 判断物品所在位置是不是“在星核上方”：所在格是星核，或正下方一格是星核。
     *
     * @param level 服务端维度
     * @param pos   物品实体所在方块坐标
     * @return 星核坐标；不在星核上方时返回 {@code null}
     */
    @Nullable
    private static BlockPos findCoreAt(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(ModBlocks.STAR_CORE.get())) {
            return pos;
        }
        BlockPos below = pos.below();
        if (level.getBlockState(below).is(ModBlocks.STAR_CORE.get())) {
            return below.immutable();
        }
        return null;
    }

    /**
     * 一条待判定的掉落物记录。
     *
     * @param entity    物品实体
     * @param player    丢出它的玩家（用于上限提示与权限判定）
     * @param createdAt 生成时的游戏刻（用于超时放弃）
     * @param kind      这堆物品属于哪种风味操作
     */
    private record Pending(ItemEntity entity, ServerPlayer player, long createdAt, Kind kind) {
    }

    /**
     * 落到星核上方之后要执行哪种操作。
     */
    private enum Kind {
        /** 风味材料：附加 / 升级。 */
        MATERIAL,
        /** 褪星露：取下风味。 */
        SOLVENT,
        /** 风味结晶：贴回风味。 */
        CRYSTAL
    }
}
