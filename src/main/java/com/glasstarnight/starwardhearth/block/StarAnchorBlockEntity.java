package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.chunk.StarAnchorTickets;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 星锚方块实体：保存**这一台**星锚自己的设置，并在区块读档后重新申请强制加载。
 *
 * <p>每台星锚的范围与启停存在自己的 NBT 里（{@code radiusChunks} / {@code enabled}），
 * 通过右键打开的 GUI 修改——不再共用一份全局半径配置；服主的总开关仍在 {@code Config}。</p>
 *
 * <p>为什么用方块实体存：同一世界里不同星锚的用途不同（有的只要自身区块，有的需要
 * 3×3），全局配置只能给一个统一值。NBT 随方块实体落盘，精准采集搬走后再放下也会带着
 * 设置走。</p>
 */
public class StarAnchorBlockEntity extends BlockEntity {

    /** NBT 键：这台星锚是否启用。 */
    private static final String KEY_ENABLED = "enabled";

    /** NBT 键：这台星锚的加载半径（区块）。 */
    private static final String KEY_RADIUS_CHUNKS = "radiusChunks";

    /** 这台星锚是否启用（停用时保留方块、不申请 ticket）。 */
    private boolean enabled = true;

    /** 这台星锚的加载半径（区块），默认只加载自身。 */
    private int radiusChunks = StarAnchorTickets.DEFAULT_RADIUS_CHUNKS;

    /**
     * 构造方块实体。
     *
     * @param pos   方块坐标
     * @param state 方块状态
     */
    public StarAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STAR_ANCHOR.get(), pos, state);
    }

    /**
     * 把设置写进存档 NBT。
     *
     * <p>存档落盘与 {@link #getUpdateTag()} 都会走到这里：前者让设置随世界保存，后者让
     * 原版方块实体通道能把设置发给周围客户端；GUI 打开时另由网络包带一份权威值。</p>
     *
     * @param tag 要写入的 NBT
     */
    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean(KEY_ENABLED, enabled);
        tag.putInt(KEY_RADIUS_CHUNKS, radiusChunks);
    }

    /**
     * 把当前设置写进发给客户端的更新标签。
     *
     * <p>{@code BlockEntity#getUpdateTag} 默认返回空标签、不会调用 {@link #saveAdditional}：
     * 不重写的话 {@code ServerLevel#sendBlockUpdated} 发出去的是空数据，客户端会把这块
     * 方块实体按「旧存档缺键」重载成默认的启用 + 仅自身区块。这里直接复用落盘字段，
     * 保证其它客户端看到的设置与存档一致。</p>
     *
     * @return 只含本台设置的更新标签
     */
    @Override
    public CompoundTag getUpdateTag() {
        return this.saveWithoutMetadata();
    }

    /**
     * 从存档 NBT 读回设置。
     *
     * <p><b>旧存档兼容</b>：加 GUI 之前星锚没有自己的设置，缺键时按「启用、仅自身区块」
     * 处理，而不是把缺键当成停用——否则升级后旧星锚会全部静默失效。</p>
     *
     * @param tag 存档 NBT
     */
    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        enabled = !tag.contains(KEY_ENABLED) || tag.getBoolean(KEY_ENABLED);
        radiusChunks = clampRadius(tag.getInt(KEY_RADIUS_CHUNKS));
    }

    /** @return 这台星锚是否启用 */
    public boolean isEnabled() {
        return enabled;
    }

    /** @return 这台星锚的加载半径（区块） */
    public int radiusChunks() {
        return radiusChunks;
    }

    /**
     * 应用界面提交的新设置：写字段、标脏、并立刻按新设置重算 ticket。
     *
     * <p>先标脏再重算：即使重算失败（比如世界正在卸载），NBT 里的新设置也要能落盘，
     * 下次读档时会按新值重新校准。</p>
     *
     * @param newEnabled     是否启用
     * @param newRadiusChunks 加载半径（会被夹到 0~上限）
     */
    public void applyConfig(boolean newEnabled, int newRadiusChunks) {
        enabled = newEnabled;
        radiusChunks = clampRadius(newRadiusChunks);
        setChanged();
        refreshTickets();
    }

    /**
     * 把半径夹到合法范围（0~{@link StarAnchorTickets#MAX_RADIUS_CHUNKS}）。
     *
     * @param value 原始值
     * @return 夹取后的值
     */
    private static int clampRadius(int value) {
        return Math.min(Math.max(value, StarAnchorTickets.DEFAULT_RADIUS_CHUNKS),
                StarAnchorTickets.MAX_RADIUS_CHUNKS);
    }

    /**
     * 区块读档后重新申请强制加载。
     *
     * <p>与放置时的 {@code onPlace} 重复调用是安全的：{@link StarAnchorTickets#apply}
     * 对同一个 owner + 区块幂等。客户端也会加载这个方块实体，这里只处理服务端。</p>
     */
    @Override
    public void onLoad() {
        super.onLoad();
        refreshTickets();
    }

    /**
     * 按这台星锚当前的启停与半径重新校准 ticket（申请或撤销）。
     *
     * <p>供方块放置与读档两处调用；客户端直接跳过。</p>
     */
    public void refreshTickets() {
        if (level instanceof ServerLevel serverLevel) {
            StarAnchorTickets.apply(serverLevel, worldPosition, enabled, radiusChunks);
        }
    }
}
