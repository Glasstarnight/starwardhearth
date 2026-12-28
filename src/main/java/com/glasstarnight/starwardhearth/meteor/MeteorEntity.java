package com.glasstarnight.starwardhearth.meteor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.FallenStarClusterBlock;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.client.MeteorClientEffects;
import com.glasstarnight.starwardhearth.damage.ModDamageTypes;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.stat.ModStats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 流星实体：从高空俯冲而下的发光投掷物。
 *
 * <p>职责与判定规则：</p>
 * <ul>
 *     <li><b>移动</b>：**不施加重力、不加阻尼的匀速直线**（自己用 {@code setPos} 推进，
 *         不走 {@code move()} 物理、也不在 tick 里改速度）——轨迹 100% 由生成时的
 *         「起点 → 落点」决定，斜度完全可控（{@code meteor.glideDistance} 管水平掠行、
 *         {@code meteor.fallHeight} 管生成高度）。别在这里加 `motion.y -= 0.04` 之类的
 *         重力：那会让斜度随高度不断变化，反而不好把控；</li>
 *     <li><b>坠入流体</b>（服务端权威）：流星本体所在格、或方块命中的落点格是水 / 岩浆等
 *         任意流体时，默认**直接消失、不产生任何产物**（不结落星簇也不掉星尘）；配置
 *         {@code meteor.dropDustInFluid} 打开后改为掉一枚星尘（仍不结落星簇）。流体没有
 *         碰撞箱，命中裁剪会穿过水去命中水底；若不先拦下，落点判定会把水格当成可替换
 *         方块种上落星簇（单层水被整格盖掉）；</li>
 *     <li><b>命中方块</b>（服务端权威）：非流体落点按配置概率在落点生成「落星簇」，否则生成
 *         「落星尘」掉落物；落点不满足放置条件（不可替换 / 下方不实）时同样直接掉星尘，
 *         宁可掉产物也不让流星凭空消失。**撞到侧面 / 底面同样按落地处理**（不做竖直
 *         下坠——流星一碰就碎，刻意保留该表现）；</li>
 *     <li><b>命中玩家</b>（服务端权威）：按配置值扣血（自定义伤害类型
 *         {@code starwardhearth:meteor_strike}），随后直接生成落星尘掉落物——
 *         不论概率，击中玩家的流星不再生成落星簇；</li>
 *     <li><b>命中其它生物</b>：配置 {@code meteor.damageMobs} 开启（默认）时同样按
 *         {@code meteor.damage} 扣血，然后流星碎裂（不产生落星尘）；关闭后流星直接穿过；</li>
 *     <li><b>粒子</b>：金色尾迹与落地迸发全部由客户端渲染（{@link MeteorClientEffects}，
 *         可配置），服务端不生成任何粒子；</li>
 *     <li><b>兜底</b>：存活超过按路径算出的寿命（至少 30 秒）、或坠入虚空下方即自毁，
 *         防止永不消失的实体堆积；寿命由生成方写入并在 NBT 中保存。</li>
 * </ul>
 *
 * <p>客户端也会跑一遍命中检测（与移动逻辑同路径），但客户端分支只负责在命中帧
 * 撒迸发粒子，所有产物 / 伤害都等服务端权威分支处理。</p>
 */
public class MeteorEntity extends Projectile {

    /**
     * 最大存活时间（tick）。
     *
     * <p>服务端生成时按起点到落点的实际路径设置（至少 30 秒），并随存档保存；
     * 客户端与旧存档缺省用 {@link MeteorFlight#DEFAULT_MAX_LIFE_TICKS}，覆盖全部合法配置，
     * 不会在服务端之前提前自毁。</p>
     */
    private int maxLifeTicks = MeteorFlight.DEFAULT_MAX_LIFE_TICKS;

    /** 存活计时（tick）：用于兜底自毁；随存档保存，重载后不会重新计时。 */
    private int life;

    /**
     * 客户端是否已撒过落地迸发粒子（纯客户端标志，不存档）。
     *
     * <p>服务端 discard 后客户端实体会晚一两刻才收到移除包，期间可能重复命中——
     * 用这个标志保证迸发只撒一次。</p>
     */
    private boolean clientBurstDone;

    /**
     * 供原版实体工厂（{@code EntityType.Builder.of}）调用的构造。
     *
     * <p>从存档 / 网络读取时走这里，位置与速度随后由原版流程灌入。</p>
     *
     * @param type  实体类型（{@link ModEntities#METEOR}）
     * @param level 所在世界
     */
    public MeteorEntity(EntityType<? extends MeteorEntity> type, Level level) {
        super(type, level);
    }

    /**
     * 生成一颗流星：位置 = 下落起点，速度 = 指向落点的直线速度。
     *
     * @param level    所在世界（服务端）
     * @param position 起点（世界坐标）
     * @param velocity 初速度（格 / tick）
     */
    public MeteorEntity(Level level, Vec3 position, Vec3 velocity) {
        this(level, position, velocity, MeteorFlight.DEFAULT_MAX_LIFE_TICKS);
    }

    /**
     * 生成一颗带指定寿命的流星（服务端按实际路径设置；测试可用默认构造）。
     *
     * @param level        所在世界（服务端）
     * @param position     起点（世界坐标）
     * @param velocity     初速度（格 / tick）
     * @param maxLifeTicks 最晚存活刻数（至少 1）
     */
    MeteorEntity(Level level, Vec3 position, Vec3 velocity, int maxLifeTicks) {
        this(ModEntities.METEOR.get(), level);
        this.moveTo(position.x, position.y, position.z, 0.0F, 0.0F);
        this.setDeltaMovement(velocity);
        this.maxLifeTicks = Math.max(1, maxLifeTicks);
    }

    /**
     * 同步数据：流星没有任何需要跟踪的动态状态（位置与速度由原版机制处理），留空。
     */
    @Override
    protected void defineSynchedData() {
    }

    /**
     * 每 tick 推进：客户端撒尾迹粒子，两端共同移动并做命中检测。
     */
    @Override
    public void tick() {
        super.tick();
        this.life++;

        // 客户端专属粒子必须隔离在 client 包里（专用服务器不加载 Minecraft 等客户端类）；
        // 服务端走不到这个 if 分支，因此永远不会解析客户端类
        if (this.level().isClientSide) {
            MeteorClientEffects.spawnTrailParticles(this);
        }

        // 直线飞行：投掷物同款写法（不 move()，避免步进物理把流星“卡”在方块边）。
        // 刻意不施加重力 / 阻尼：速度恒为生成时给定的向量，斜度完全由起点与落点决定
        Vec3 motion = this.getDeltaMovement();
        this.setPos(this.getX() + motion.x, this.getY() + motion.y, this.getZ() + motion.z);

        // 坠入流体（水 / 岩浆 / 模组流体）的流星按 meteor.dropDustInFluid 收尾：
        // 默认直接消失、不产生任何产物；开关打开则改掉一枚星尘（仍不结簇）。
        // 流体没有碰撞箱：命中裁剪走 Fluid.NONE 会穿过水去命中水底，若不先拦下，
        // 落点判定会把水格当成可替换方块种上落星簇（单层水被整格盖掉）。
        // 只由服务端决定是否消失；客户端在收到移除包前会多飞一两刻。
        if (!this.level().isClientSide && !this.level().getFluidState(this.blockPosition()).isEmpty()) {
            this.finishInFluid(Vec3.atCenterOf(this.blockPosition()));
            return;
        }

        // 命中检测：沿本 tick 的移动向量做一次方块 + 实体裁剪
        HitResult hitResult = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hitResult.getType() != HitResult.Type.MISS) {
            // 客户端命中帧：撒落地迸发粒子（纯视觉，只撒一次）
            if (this.level().isClientSide && !this.clientBurstDone) {
                MeteorClientEffects.spawnImpactBurst(hitResult.getLocation());
                this.clientBurstDone = true;
            }
            // 服务端（与客户端的产物占位）：onHit 内部按类型分派 onHitBlock / onHitEntity
            this.onHit(hitResult);
        }

        // 兜底自毁：超时或坠入虚空
        if (this.life > this.maxLifeTicks || this.getY() < this.level().getMinBuildHeight() - 32) {
            this.discard();
        }
    }

    /**
     * 命中实体：玩家——按配置值扣血并直接生成落星尘；其它生物——按配置决定是否扣血。
     *
     * @param result 实体命中结果
     */
    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (this.level().isClientSide) {
            return;
        }
        Entity target = result.getEntity();
        if (target instanceof Player player) {
            if (player.isAlive() && !player.isSpectator()) {
                if (Config.meteorDamage > 0.0D) {
                    player.hurt(ModDamageTypes.meteorStrike(this.level(), this), (float) Config.meteorDamage);
                }
                // 击中玩家的流星不再生成落星簇，直接掉落星尘（需求原文如此）；
                // 另有配置概率（meteor.keyFromImpactChance）额外掉一枚星引之钥——这是"等流星"
                // 这条获取链的入口之一，与落星簇破坏一起保证钥匙不会卡死在单一来源
                this.dropStarDust(player.position());
                // 统计：玩家活着且非旁观时被流星物理命中就计一次；与伤害配置无关（伤害为 0 也算被击中）
                ModStats.award(player, ModStats.METEOR_HIT);
                if (this.level().random.nextDouble() * 100.0D < Config.meteorKeyFromImpactChance) {
                    this.dropStarKey(player.position());
                }
                this.playImpactSound(1.0F);
                this.discard();
            }
            return;
        }
        // 非玩家生物：开关开启时同样扣血并碎裂（伤害值同 meteor.damage），关闭时直接穿过
        if (Config.meteorDamageMobs && target instanceof LivingEntity living
                && living.isAlive() && !living.isSpectator()) {
            if (Config.meteorDamage > 0.0D) {
                living.hurt(ModDamageTypes.meteorStrike(this.level(), this), (float) Config.meteorDamage);
            }
            this.playImpactSound(0.9F);
            this.discard();
        }
    }

    /**
     * 命中方块：按配置概率在落点生成「落星簇」，否则生成「落星尘」掉落物。
     *
     * <p><b>撞到侧面 / 底面时同样视为落地</b>（不做竖直下坠处理）：流星一碰就碎，
     * 按命中面外侧判定落点即可——这符合"流星撞到山体 / 墙面时在半空碎掉"的表现，
     * 也避免实体在复杂地形里反复改向、悬而不决。该行为是刻意保留的，勿改成滑落。</p>
     *
     * <p><b>落点格是流体时按 {@code meteor.dropDustInFluid} 收尾</b>：默认直接消失、
     * 不产生任何产物；打开后改掉一枚星尘（仍不结簇）。这既兜住一 tick 跨过流体面
     * 才命中水底的高速情况，也兜住从侧面命中水域边壁的情况；不进概率分支。</p>
     *
     * @param result 方块命中结果
     */
    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (this.level().isClientSide) {
            return;
        }
        // 服务端分支里 level() 一定是 ServerLevel（客户端已在上一行返回）
        ServerLevel level = (ServerLevel) this.level();
        BlockPos landing = result.getBlockPos().relative(result.getDirection());
        // 落点格是流体（水 / 岩浆 / 模组流体，含含水方块）：直接消失，不产生任何产物。
        // tick 中本体进入流体时会更早被拦下，这里兜住一 tick 跨过水格或从侧面命中水域的情况
        if (!level.getFluidState(landing).isEmpty()) {
            this.finishInFluid(Vec3.atCenterOf(landing));
            return;
        }
        double clusterChance = Config.meteorClusterChance / 100.0D;
        if (level.random.nextDouble() < clusterChance && this.tryPlaceCluster(level, landing)) {
            level.playSound(null, landing, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
        } else {
            this.dropStarDust(Vec3.atCenterOf(landing));
            level.playSound(null, landing, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 0.8F, 0.7F);
        }
        this.discard();
    }

    /**
     * 流星坠入流体后的收尾：默认直接消失、不产生任何产物；{@code meteor.dropDustInFluid}
     * 打开时改为掉落一枚落星尘。
     *
     * <p>无论开关如何都不结落星簇——落星簇会替换落点格，把单层水体整格覆盖掉。</p>
     *
     * @param pos 星尘生成位置（流体格中心）
     */
    private void finishInFluid(Vec3 pos) {
        if (Config.meteorDropDustInFluid) {
            this.dropStarDust(pos);
        }
        this.discard();
    }

    /**
     * 尝试在落点放置「落星簇」。
     *
     * <p>两个前置条件：目标格可替换（空气 / 草等；流体落点已在 {@link #onHitBlock} 提前
     * 拦截），且落星簇方块状态在该位置
     * {@code canSurvive}（下方是实心顶面）。任一不满足即放置失败。</p>
     *
     * <p>朝向在四个水平方向里随机挑一个：流星落地不是玩家摆放，不该有统一的正面。</p>
     *
     * <p>成功放置且配置的寿命大于 0 时，排一次计划刻：到期由
     * {@code FallenStarClusterBlock#tick} 弹出产物并移除。玩家放置的簇不经过这里，
     * 永不排程（{@code NATURAL = false}）。</p>
     *
     * @param level   服务端世界
     * @param landing 落点（命中面外侧一格）
     * @return 放置成功返回 {@code true}
     */
    private boolean tryPlaceCluster(ServerLevel level, BlockPos landing) {
        BlockState existing = level.getBlockState(landing);
        if (!existing.isAir() && !existing.canBeReplaced()) {
            return false;
        }
        // 朝向随机：流星落下的结晶不跟玩家视线走，四向等概率
        Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(level.random);
        BlockState cluster = ModBlocks.FALLEN_STAR_CLUSTER.get().defaultBlockState()
                .setValue(FallenStarClusterBlock.FACING, facing)
                .setValue(FallenStarClusterBlock.NATURAL, true);
        if (!cluster.canSurvive(level, landing)) {
            return false;
        }
        level.setBlock(landing, cluster, Block.UPDATE_ALL);
        // 只给流星生成的簇排时限（0 = 永不消失，不排程）
        int lifetimeTicks = Config.meteorClusterLifetimeTicks;
        if (lifetimeTicks > 0) {
            level.scheduleTick(landing, cluster.getBlock(), lifetimeTicks);
        }
        return true;
    }

    /**
     * 在指定位置生成一枚「落星尘」掉落物（带轻微四散初速，看起来像迸出来的星屑）。
     *
     * @param pos 掉落位置
     */
    private void dropStarDust(Vec3 pos) {
        this.dropItem(new ItemStack(ModItems.STAR_DUST.get()), pos);
    }

    /**
     * 在指定位置额外掉一枚「星引之钥」（与星尘同一套弹跳表现）。
     *
     * @param pos 掉落位置
     */
    private void dropStarKey(Vec3 pos) {
        this.dropItem(new ItemStack(ModItems.STAR_KEY.get()), pos);
    }

    /**
     * 生成一枚带轻微四散初速的掉落物。
     *
     * @param stack 要掉落的物品
     * @param pos   掉落位置
     */
    private void dropItem(ItemStack stack, Vec3 pos) {
        Level level = this.level();
        ItemEntity item = new ItemEntity(level, pos.x, pos.y, pos.z, stack);
        item.setDefaultPickUpDelay();
        item.setDeltaMovement(
                (level.random.nextDouble() - 0.5D) * 0.2D,
                0.15D + level.random.nextDouble() * 0.1D,
                (level.random.nextDouble() - 0.5D) * 0.2D);
        level.addFreshEntity(item);
    }

    /**
     * 落地 / 击中音效（借用原版紫水晶簇音，占位；后续换专属音效时替换这里的常量）。
     *
     * @param pitch 音调
     */
    private void playImpactSound(float pitch) {
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.WEATHER, 1.2F, pitch);
    }

    /**
     * 可见距离：流星从落点上方约 64 格、水平约 36~60 格外斜掠而来，可能出现在
     * 玩家周围 120 格以内——默认按实体尺寸算的可见距离（约 32 格）远不够，
     * 放宽到 160 格，保证从远处就能看到流星划过。
     *
     * @param distance 与相机距离的平方
     * @return 是否应该渲染
     */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance <= 160.0D * 160.0D;
    }

    /**
     * 存档：保存存活计时（兜底自毁不因重载重新计时）。
     *
     * @param tag 目标 NBT
     */
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Life", this.life);
        // 寿命按本次路径算出：读档后不能退回客户端缺省值，否则长路径会在半空提前消失
        tag.putInt("MaxLife", this.maxLifeTicks);
    }

    /**
     * 读档：恢复存活计时。
     *
     * @param tag 来源 NBT
     */
    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.life = tag.getInt("Life");
        // 旧存档没有 MaxLife：退回缺省值（2400），保持旧行为且不会缩短长路径寿命
        this.maxLifeTicks = tag.contains("MaxLife")
                ? Math.max(1, tag.getInt("MaxLife"))
                : MeteorFlight.DEFAULT_MAX_LIFE_TICKS;
    }
}
