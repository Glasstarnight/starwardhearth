package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * 星引领域的**唯一事件执行者**：把“在领域里要做什么”翻译成三条服务端规则。
 *
 * <p>领域本身是纯数据（{@link Domain}），查询由 {@link DomainIndex} 负责；本类只做三件事：</p>
 * <ol>
 *     <li><b>免坠落伤害</b>：{@link #onLivingFall}——落点在本人的领域里就取消这一次坠落；</li>
 *     <li><b>抑制自然刷怪</b>：{@link #onFinalizeSpawn}——生成位置在领域里就把这次生成取消；</li>
 *     <li><b>保护方块不被爆炸破坏</b>：{@link #onExplosionDetonate}——把领域内的方块从
 *         受影响列表里剔掉（伤害、音效、粒子照旧，只保方块）。</li>
 * </ol>
 *
 * <p><b>为什么是“世界规则”而不是“个人效果”</b>：三条里有两条（刷怪、爆炸）作用于世界本身，
 * 服务端只有一个世界，不可能“A 看到领域、B 看不到”。因此领域一旦存在就<b>对所有人一致</b>：
 * 免摔与增益这类“个人体验”未来可以按可见性过滤，但世界规则不行。这也是本模组唯一一处
 * 刻意不区分公有 / 私有的玩法——私有星引的领域照样会抑制刷怪。</p>
 *
 * <p><b>性能</b>：三条规则都在最便宜的时机短路——先判配置开关、再判事件类型 / 阵营，
 * 最后才查索引；索引本身带区块标记，没被领域覆盖的区块一次哈希就排除。爆炸是偶发事件，
 * 刷怪事件的数量级也远小于“每 tick 每个玩家上万次”的说法（原版在位置合法后才派发）。</p>
 *
 * <p><b>风味与配置谁优先</b>：三条都先读 {@link DomainIndex#rulesAt}，风味给出非 {@code null}
 * 的值时<b>以风味为准</b>，{@code null} 时回落到配置。{@code domain_mob} 因此既可以是
 * 黑名单（点名拦），也可以是白名单（{@code only: true}，领域内只允许点名的自然生成）；
 * 白名单与黑名单并列，<b>即使刷怪抑制被配置关掉也照样生效</b>（同一套「额外拦」语义）。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainHandler {

    /** 工具类，禁止实例化。 */
    private DomainHandler() {
    }

    /**
     * 坠落结算：**落点在领域里就免掉这一次坠落伤害**。
     *
     * <p>只对服务端玩家生效——生物是否免摔由配置决定（默认不处理，避免摔死的鸡、
     * 掉落的怪这类意外）。取消事件后同时清零坠落距离，免得下一次落地又按累计高度结算。</p>
     *
     * <p>“落点在领域里”而不是“起跳点在领域里”：玩家从领域外跳进领域、摔在领域内的地面上，
     * 直觉上应该不受伤；反过来从领域里往外跳、摔在领域外，仍然按原版受伤。</p>
     *
     * @param event 生物落地事件
     */
    @SubscribeEvent
    public static void onLivingFall(LivingFallEvent event) {
        if (!Config.domainEnabled) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        DomainRules rules = DomainIndex.rulesAt(level, player.blockPosition());
        if (rules == null) {
            return;
        }
        // 风味可以强制开启或关闭这一条：null = 沿用配置，非 null = 以风味为准
        boolean protect = rules.fallDamage() != null
                ? rules.fallDamage()
                : Config.domainFallDamageProtection;
        if (!protect) {
            return;
        }
        event.setCanceled(true);
        player.resetFallDistance();
    }

    /**
     * 生物生成：**生成位置在领域里就取消这次生成**。
     *
     * <p><b>1.20.1 的事件链</b>（Forge 自 1.19.4 / 45.0.23 起重构过，旧代码里的
     * {@code LivingSpawnEvent.CheckSpawn} 已经不存在）：{@code SpawnPlacementCheck}
     * （实体创建前）→ {@code PositionCheck}（实体已创建、检查位置）→
     * {@code FinalizeSpawn}（初始化，此时还能取消生成）。这里挂在 {@code FinalizeSpawn} 上，
     * 并且必须用 {@link MobSpawnEvent.FinalizeSpawn#setSpawnCancelled(boolean)} 取消——
     * 单纯 {@code setCanceled(true)} 只阻止 {@code Mob#finalizeSpawn} 被调用，**实体照样会
     * 进入世界**，这是 Forge 文档明确写着的坑。</p>
     *
     * <p><b>关于“是不是最优解”</b>：{@code FinalizeSpawn} 时实体已经构造并摆好位置，所以
     * 原版选区块 / 算 mobcap / 选位置 / 跑合法性检查的开销一分不少，能省掉的只是“实体进入
     * 世界”。要连这些尝试一起省掉，只能用 {@code SpawnPlacementCheck} / {@code PositionCheck}
     * 提前拒绝，或者 Mixin {@code NaturalSpawner}——前者语义没这么直接，后者本项目坚持零
     * Mixin。实测触发次数远小于尝试次数（位置合法性检查会先淘汰大部分随机点），代价可接受。</p>
     *
     * <p><b>默认只拦自然刷怪</b>（{@code NATURAL}）与区块生成刷怪（{@code CHUNK_GENERATION}）；
     * 刷怪笼默认放过——领域里摆刷怪塔是玩家的自由，是否连它一起拦交给配置。
     * 刷怪蛋、繁殖、命令召唤用别的 {@code MobSpawnType}，一律放行。</p>
     *
     * @param event 生物生成初始化事件
     */
    @SubscribeEvent
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (!Config.domainEnabled) {
            return;
        }
        if (!isBlockedSpawnReason(event.getSpawnType())) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        // MobSpawnEvent 已经把 getEntity() 收窄成 Mob，直接取即可：
        // 再写 instanceof Mob 会被 Java 当成“恒真”的编译错误（模式类型与表达式类型相同）
        Mob mob = event.getEntity();
        // 先查索引：domain_mob 可能点名要拦动物 / 指定实体，不能先按“只拦怪物”放行
        DomainRules rules = DomainIndex.rulesAt(level, BlockPos.containing(event.getX(), event.getY(), event.getZ()));
        if (rules == null) {
            return;
        }
        // 风味优先于配置：null = 沿用配置，非 null = 以风味为准
        boolean protect = rules.spawn() != null ? rules.spawn() : Config.domainSpawnProtection;
        // domain_mob 是“额外拦”：即使刷怪抑制被关掉，它点名的生物仍然不生成
        boolean namedBlock = rules.blocksMob(mob.getType());
        // 白名单（only = true）是反向用法：领域内只允许生成点名的生物，其余一律拦
        boolean whitelistBlock = rules.blocksMobByWhitelist(mob.getType());
        if (!protect && !namedBlock && !whitelistBlock) {
            return;
        }
        // 配置只拦怪物时，非怪物默认放行——除非风味点名要拦 / 白名单不放行
        if (Config.domainSpawnMonstersOnly
                && mob.getType().getCategory() != MobCategory.MONSTER
                && !namedBlock && !whitelistBlock) {
            return;
        }
        // 必须用 setSpawnCancelled：只 setCanceled 的话实体仍会进入世界
        event.setSpawnCancelled(true);
    }

    /**
     * 爆炸结算：**只把领域内的方块从“受影响方块”列表里剔掉**。
     *
     * <p>为什么不用 {@code ExplosionEvent.Start} 取消整个爆炸：那会连伤害、音效、粒子、
     * TNT 冲击一起抹掉，等于“领域内禁止爆炸”，语义太重；而 {@code Detonate} 允许精确地
     * “只保护方块”——爆炸照炸、人照受伤，只是领域内的墙和地板不消失，这也是保护区类模组的
     * 通行做法。</p>
     *
     * <p><b>按方块逐个判断，不按爆炸源判断</b>：这样“领域外炸进来”的冲击波挡得住，
     * “领域内炸出去”的照样会破坏领域外的方块，直觉正确。</p>
     *
     * <p><b>成本</b>：每个受影响方块一次 {@link DomainIndex#covers}，其中绝大多数在
     * 区块标记那一步就返回；一次苦力怕爆炸几十到几百个方块、TNT / 末地水晶也就一两千个，
     * 相对原版逐个 {@code setBlock} 的开销可以忽略。订阅优先级设为 {@link EventPriority#LOWEST}，
     * 让自己尽量最后过滤——万一别的模组也往列表里加方块，后处理才不会漏。</p>
     *
     * @param event 爆炸引爆事件
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!Config.domainEnabled) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<BlockPos> affected = event.getAffectedBlocks();
        if (affected.isEmpty()) {
            return;
        }
        // 逐个方块查规则：风味可以单独关闭 / 开启某一颗星的防爆。
        // 未命中领域的位置在区块标记那一步就返回 null，成本与原实现同量级。
        affected.removeIf(pos -> {
            DomainRules rules = DomainIndex.rulesAt(level, pos);
            if (rules == null) {
                return false;
            }
            return rules.explosion() != null ? rules.explosion() : Config.domainExplosionProtection;
        });
    }

    /**
     * 判断某种生成原因是否该被领域拦下。
     *
     * <p>只处理三种：自然刷怪（{@code NATURAL}）永远拦，区块生成刷怪（{@code CHUNK_GENERATION}）
     * 与刷怪笼（{@code SPAWNER}）可配。其余（生物蛋、繁殖、命令、事件刷怪……）一律放行，
     * 保证“领域”不会变成玩家自己摆怪也摆不出来的怪地方。</p>
     *
     * @param reason 生成原因
     * @return 需要拦下返回 {@code true}
     */
    private static boolean isBlockedSpawnReason(MobSpawnType reason) {
        if (reason == MobSpawnType.NATURAL) {
            return true;
        }
        if (reason == MobSpawnType.CHUNK_GENERATION) {
            return Config.domainSpawnBlockChunkGeneration;
        }
        if (reason == MobSpawnType.SPAWNER) {
            return Config.domainSpawnBlockSpawners;
        }
        return false;
    }
}
