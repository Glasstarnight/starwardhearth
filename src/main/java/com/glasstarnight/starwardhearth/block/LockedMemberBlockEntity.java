package com.glasstarnight.starwardhearth.block;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.model.data.ModelData;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 锁定成员方块实体：记录「被锁定前」的原方块状态，以及这台锁定方块归属的星核坐标。
 *
 * <p>星引结构激活时，会把成员方块（底座 / 立柱）替换成 {@link LockedMemberBlock}，
 * 本实体负责记住「它原来是什么方块」——解除结构时换回原方块、被真正破坏时掉落原方块、
 * 客户端渲染时画成原方块的外观，都靠这份记录。</p>
 *
 * <p>{@code corePos} 是归属星核的坐标：破坏锁定方块时直接反查星核（比遍历注册表查表更直接）。</p>
 *
 * <p><b>原方块状态的解析时机</b>：{@code load} 时方块实体的 {@code level} 还没就位，
 * 而 {@code NbtUtils.readBlockState} 需要世界的方块注册表（{@code HolderGetter}），
 * 因此 {@code load} 只存原始 NBT；等 {@link #setLevel(Level)} 被调用（区块加载 / 客户端
 * 收到数据包）时立刻解析并缓存。这一步不能省——{@link #getOriginalState()} 会被实体碰撞的
 * {@code getCollisionShape} 每帧多次调用，把它留在热路径上做 NBT 解析会拖慢玩家移动。</p>
 */
public class LockedMemberBlockEntity extends BlockEntity {

    /** 日志。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** NBT 中保存原方块状态的键名。 */
    private static final String KEY_ORIGINAL_STATE = "original_state";

    /** NBT 中保存归属星核坐标的键名。 */
    private static final String KEY_CORE_POS = "core_pos";

    /** NBT 中保存「碰撞形状快照」的键名（每个元素是一组 min/max 六个 double）。 */
    private static final String KEY_COLLISION_BOXES = "collision_boxes";

    /** 碰撞快照里单个 AABB 的键名。 */
    private static final String KEY_MIN_X = "min_x";
    private static final String KEY_MIN_Y = "min_y";
    private static final String KEY_MIN_Z = "min_z";
    private static final String KEY_MAX_X = "max_x";
    private static final String KEY_MAX_Y = "max_y";
    private static final String KEY_MAX_Z = "max_z";

    /** 被锁定前的原方块状态；已解析缓存，未解析时为 {@code null}。 */
    @Nullable
    private BlockState originalState;

    /** 原方块状态的原始 NBT；{@code load} 时先存这里，待需要时再解析。 */
    @Nullable
    private CompoundTag originalStateTag;

    /** 归属星核坐标；未记录时为 {@code null}。 */
    @Nullable
    private BlockPos corePos;

    /**
     * 锁定时算出的「原方块碰撞形状」快照（拆成 AABB 存）。
     *
     * <p>为什么要存快照：部分模组方块的碰撞形状依赖它们**自己的方块实体**。锁定会把原方块
     * 换成本方块、连带换掉方块实体，之后再问原方块要碰撞形状就会得到空（玩家直接穿过）。
     * 因此必须在**换掉之前**（原方块实体还在时）把形状算好带走，并持久化——否则读档后
     * 快照丢失，问题会重新出现。</p>
     */
    private List<AABB> collisionBoxes = List.of();

    /** 由 {@link #collisionBoxes} 懒构建的 {@link VoxelShape} 缓存。 */
    @Nullable
    private VoxelShape collisionShapeCache;

    /**
     * 正在执行 {@link #restore(Level)} 时置位。
     *
     * <p>还原会把本格换回原方块，必然触发 {@code LockedMemberBlock#onRemove}；那条路径是
     * 正常还原而不是“成员被外力挖掉”，方块自愈逻辑要据此跳过。只存运行时字段，不写 NBT。</p>
     */
    private boolean restoring;

    /**
     * 锁定时拿到的**原始** {@link VoxelShape}（仅运行时持有，不写入 NBT）。
     *
     * <p>为什么不能只存 AABB：把形状拆成 AABB 再重建时，超出方块格的碰撞形状（例如 Create
     * 石墙那种 1.5 格高的柱）可能丢掉超格部分，玩家就只剩 1.0 格能站。运行时直接引用原始
     * 形状可以完全避开这个精度问题；读档后没有这份引用，才退回 AABB 重建（并在返回前裁剪）。</p>
     */
    @Nullable
    private VoxelShape liveCollisionShape;

    /**
     * 构造方块实体。
     *
     * @param pos   方块坐标
     * @param state 方块状态
     */
    public LockedMemberBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LOCKED_MEMBER.get(), pos, state);
    }

    /**
     * 方块实体挂到世界上时调用：借着此刻 {@code level} 已经就位，提前把原方块状态解析出来。
     *
     * <p>为什么不等到用时再懒解析：{@link #getOriginalState()} 会被实体碰撞的
     * {@code getCollisionShape} 高频调用（每次移动检测都会经过
     * {@code CollisionGetter#getBlockCollisions}），把 NBT 解析塞在那条热路径上等于在
     * 玩家移动时做一次注册表查询 + 反序列化。这里在区块加载 / 客户端收到数据包时一次性
     * 解析好，之后全程只读缓存字段。</p>
     *
     * @param level 所在世界（允许 {@code null}，此时跳过解析，等首次使用时再走懒解析）
     */
    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        // 解析失败会返回 null（并把原始 NBT 清掉、不再反复重试），调用方按整块兜底
        BlockState original = getOriginalState();
        // 旧存档 / 旧版本结构没有碰撞快照时，趁现在补算一次（原方块如果依赖自己的方块实体，
        // 这里算不出来，仍然需要重新激活结构才会在锁定前留下快照）
        if (collisionBoxes.isEmpty() && original != null && !original.isAir()) {
            // 注意：这里不能走 setCollisionShapeSnapshot —— 它末尾的 setChanged() 会反向
            // 请求当前区块，而此刻区块还在反序列化中，专用服务端会直接自锁（启动卡在生成）
            applyCollisionShape(original.getCollisionShape(level, worldPosition, CollisionContext.empty()));
        }
        // 客户端：方块实体数据到位后让区块网格重建一次，动态模型才能拿到原方块状态
        requestModelDataUpdate();
    }

    /**
     * 供动态 BakedModel 读取的原方块状态。
     *
     * <p>只有「探针开关」路径会用到；返回 EMPTY 时渲染器会退回到锁定方块自己的模型
     * （星核激活贴图），因此不会出现隐形方块。</p>
     *
     * @return 含原方块状态的 model data；没有记录时为 EMPTY
     */
    @Override
    public ModelData getModelData() {
        BlockState original = getOriginalState();
        if (original == null || original.isAir() || original.getBlock() instanceof LockedMemberBlock) {
            return ModelData.EMPTY;
        }
        return ModelData.builder().with(LockedMemberBlock.ORIGINAL_STATE, original).build();
    }

    /**
     * 查询被锁定前的原方块状态。
     *
     * <p>正常情况下 {@link #setLocked(BlockState, BlockPos, VoxelShape)} 已直接写入解析好的状态、
     * {@link #setLevel(Level)} 又在区块就位时补解析一次；这里保留懒解析兜底，用于
     * 「先 load、后设 level」这类漏网时序。解析失败（方块被卸载 / 存档损坏）返回 {@code null}，
     * 调用方按「没有原方块」兜底。</p>
     *
     * @return 原方块状态；无记录或解析失败时为 {@code null}
     */
    @Nullable
    public BlockState getOriginalState() {
        if (originalState == null && originalStateTag != null && level != null) {
            try {
                // 1.20.1 没有 RegistryAccess#holderLookup，也没有 Registry 直接实现 HolderGetter
                // （那都是 1.20.5+ 的事），用 registryOrThrow 取注册表后显式 asLookup()
                // 转成 HolderLookup（HolderGetter 的子接口）传给 readBlockState
                originalState = NbtUtils.readBlockState(
                        level.registryAccess().<Block>registryOrThrow(Registries.BLOCK).asLookup(), originalStateTag);
            } catch (RuntimeException e) {
                // 方块被其它模组移除或存档损坏时解析会失败，保持 null
                originalStateTag = null;
            }
        }
        return originalState;
    }

    /**
     * 查询归属星核坐标。
     *
     * @return 星核坐标；未记录时为 {@code null}
     */
    @Nullable
    public BlockPos getCorePos() {
        return corePos;
    }

    /**
     * 是否正在执行正常还原（供方块的自愈逻辑跳过本次移除）。
     *
     * @return 正在还原返回 {@code true}
     */
    public boolean isRestoring() {
        return restoring;
    }

    /**
     * 记录被锁定的原方块、归属星核，以及锁定时算好的碰撞形状快照。
     *
     * <p>{@code collisionShape} 必须在原方块**还是原方块**的时候就算好再传进来：
     * 部分模组方块的碰撞形状依赖它们自己的方块实体，一旦换成本方块就再也问不出来了。</p>
     *
     * @param originalState  原方块状态
     * @param corePos        归属星核坐标
     * @param collisionShape 原方块在当前世界 / 坐标下的碰撞形状（可为 {@code null}，表示没算）
     */
    public void setLocked(BlockState originalState, BlockPos corePos, @Nullable VoxelShape collisionShape) {
        this.originalState = originalState;
        this.originalStateTag = NbtUtils.writeBlockState(originalState);
        this.corePos = corePos.immutable();
        applyCollisionShape(collisionShape);
        // 激活是事件级日志（走 debug 约定），用于排查「锁定后方块站不住」——一眼能看出快照有没有算出来
        LOGGER.debug("[StarwardHearth] 锁定 {} → 原方块={}，碰撞快照={}",
                worldPosition, originalState,
                collisionShape == null || collisionShape.isEmpty() ? "空" : collisionShape.bounds());
        setChanged();
        // 客户端（数据包回来后）需要重建 section 才能读到新的原方块状态
        requestModelDataUpdate();
    }

    /**
     * 把本格换回「被锁定前」的原方块，并让还原后的方块补做一次自身状态检查。
     *
     * <p><b>为什么 setBlock 不够</b>：{@code setBlock(..., UPDATE_ALL)} 只把「这一格变了」
     * 通知给<b>邻居</b>，不会回调被放回去的方块自己；而原版里「支撑没了就掉」的判定
     * （树苗 / 花 / 火把 / 告示牌 / 珊瑚等）写在 {@code updateShape} / {@code canSurvive} 里。
     * 星引化期间这一格是 {@link LockedMemberBlock}，它不参与支撑判定，于是会出现：
     * 先把成员方块下面的泥土挖掉（锁定方块不理会），解除星引时只换回原方块 → 树苗带着
     * 「浮空」状态回来，直到下一次邻居扰动才掉。</p>
     *
     * <p>只补这一次检查，不复刻原方块在锁定期间的任何行为（生长 / 红石 / 植物传播）——
     * 那是「星引化 = 冻结」的既定语义，不是这里要解决的问题。</p>
     *
     * @param level 所在世界
     * @return 成功换回原方块返回 {@code true}；原方块缺失 / 为空气时返回 {@code false}
     */
    public boolean restore(Level level) {
        BlockState original = getOriginalState();
        if (original == null || original.isAir()) {
            return false;
        }
        // setBlock 会移除本方块实体（this），之后只用局部变量与 final 的 worldPosition
        BlockPos pos = worldPosition;
        // 先标记“这是正常还原”，避免 onRemove 的自愈逻辑把它当成成员被挖掉而再解除一次
        this.restoring = true;
        level.setBlock(pos, original, Block.UPDATE_ALL);
        // 按“邻居已经变化”重算一次形状：栅栏 / 玻璃板这类连接关系跟着实际邻居走
        // （不能只靠 setBlock——它只通知邻居，不重算本格）
        BlockState updated = Block.updateFromNeighbourShapes(original, level, pos);
        if (updated.isAir() || !updated.canSurvive(level, pos)) {
            // 支撑确实没了：按原版「无主破坏」的路径掉落（与原版挖掉支撑后的表现一致），
            // 而不是简单 removeBlock——否则树苗这类方块会凭空消失、什么都不掉
            Block.dropResources(original, level, pos, null, null, ItemStack.EMPTY);
            level.removeBlock(pos, false);
            return true;
        }
        if (updated != original) {
            level.setBlock(pos, updated, Block.UPDATE_ALL);
        }
        return true;
    }

    /**
     * 写入碰撞形状快照。
     *
     * @param collisionShape 原方块的碰撞形状；{@code null} 或空形状表示没有可用快照
     */
    public void setCollisionShapeSnapshot(@Nullable VoxelShape collisionShape) {
        applyCollisionShape(collisionShape);
        setChanged();
    }

    /**
     * 只写入碰撞快照字段，<b>不</b>标记方块实体已变更。
     *
     * <p>为什么必须分开：{@link #setChanged()} 会走到
     * {@code Level.blockEntityChanged} → {@code Level.getChunkAt} → {@code ServerChunkCache.getChunk}。
     * 在区块反序列化阶段（{@code ChunkSerializer.postLoadChunk} → {@code LevelChunk.setBlockEntity} →
     * {@link #setLevel(Level)}）该区块还没有标记为完成，主线程会在 {@code managedBlock} 里等待
     * 「它自己正在执行的这个任务」，形成永久自锁（专用服务端启动卡在 Preparing spawn area）。
     * 此时本来就在读盘、随后会整块保存，标脏既无意义又有害。</p>
     *
     * @param collisionShape 原方块的碰撞形状；{@code null} 或空形状表示没有可用快照
     */
    private void applyCollisionShape(@Nullable VoxelShape collisionShape) {
        // 空形状不当原始形状：否则读档补算失败时会把「空」当成有效快照，玩家直接穿过
        this.liveCollisionShape = collisionShape == null || collisionShape.isEmpty() ? null : collisionShape;
        this.collisionBoxes = collisionShape == null || collisionShape.isEmpty()
                ? List.of()
                : List.copyOf(collisionShape.toAabbs());
        this.collisionShapeCache = null;
    }

    /**
     * 取锁定时记下的碰撞形状快照。
     *
     * <p>优先返回运行时保留的**原始形状**（精度完整，包括超出方块格的部分）；读档后没有这份
     * 引用，才用 AABB 重建——重建形状可能丢掉超格部分，调用方应当在使用前裁剪到格内。</p>
     *
     * @return 碰撞形状；没有快照时为 {@code null}
     */
    @Nullable
    public VoxelShape getCollisionShapeSnapshot() {
        if (liveCollisionShape != null) {
            return liveCollisionShape;
        }
        if (collisionShapeCache == null && !collisionBoxes.isEmpty()) {
            VoxelShape merged = null;
            for (AABB box : collisionBoxes) {
                VoxelShape part = Shapes.box(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                merged = merged == null ? part : Shapes.or(merged, part);
            }
            collisionShapeCache = merged;
        }
        return collisionShapeCache;
    }

    /**
     * 将原方块状态、星核坐标与碰撞形状快照写入 NBT。
     *
     * @param tag 待写入的 NBT 标签
     */
    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (originalStateTag != null) {
            tag.put(KEY_ORIGINAL_STATE, originalStateTag);
        } else if (originalState != null) {
            tag.put(KEY_ORIGINAL_STATE, NbtUtils.writeBlockState(originalState));
        }
        if (corePos != null) {
            tag.putLong(KEY_CORE_POS, corePos.asLong());
        }
        // 快照必须存档：读档时原方块的方块实体已经不存在，无法重新计算
        if (!collisionBoxes.isEmpty()) {
            ListTag list = new ListTag();
            for (AABB box : collisionBoxes) {
                CompoundTag entry = new CompoundTag();
                entry.putDouble(KEY_MIN_X, box.minX);
                entry.putDouble(KEY_MIN_Y, box.minY);
                entry.putDouble(KEY_MIN_Z, box.minZ);
                entry.putDouble(KEY_MAX_X, box.maxX);
                entry.putDouble(KEY_MAX_Y, box.maxY);
                entry.putDouble(KEY_MAX_Z, box.maxZ);
                list.add(entry);
            }
            tag.put(KEY_COLLISION_BOXES, list);
        }
    }

    /**
     * 从 NBT 读取原方块状态、星核坐标与碰撞形状快照。
     *
     * <p>原方块状态先只存原始 NBT，等首次 {@link #getOriginalState()} 时再借助
     * {@code level} 解析（见类注释的解析时机说明）。</p>
     *
     * @param tag 区块存档中的 NBT 标签
     */
    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        originalState = null;
        originalStateTag = tag.contains(KEY_ORIGINAL_STATE) ? tag.getCompound(KEY_ORIGINAL_STATE) : null;
        corePos = tag.contains(KEY_CORE_POS) ? BlockPos.of(tag.getLong(KEY_CORE_POS)) : null;
        collisionBoxes = List.of();
        collisionShapeCache = null;
        // 读档后没有原始形状引用，只能靠下面的 AABB 重建（调用方会裁剪到格内）
        liveCollisionShape = null;
        if (tag.contains(KEY_COLLISION_BOXES, Tag.TAG_LIST)) {
            ListTag list = tag.getList(KEY_COLLISION_BOXES, Tag.TAG_COMPOUND);
            List<AABB> boxes = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                boxes.add(new AABB(entry.getDouble(KEY_MIN_X), entry.getDouble(KEY_MIN_Y),
                        entry.getDouble(KEY_MIN_Z), entry.getDouble(KEY_MAX_X),
                        entry.getDouble(KEY_MAX_Y), entry.getDouble(KEY_MAX_Z)));
            }
            collisionBoxes = List.copyOf(boxes);
        }
    }

    /**
     * 供客户端初始加载时读取的 NBT（含原方块状态，渲染需要）。
     *
     * <p>方块实体默认不会把 {@code saveAdditional} 的内容同步给客户端，而锁定方块的
     * 外观由客户端 BER 按「原方块」渲染，必须显式把原方块状态随更新包下发。</p>
     *
     * @return 含原方块与星核坐标的 NBT
     */
    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    /**
     * 供服务端向客户端下发方块实体数据的更新包。
     *
     * @return 方块实体更新包；由 {@link #getUpdateTag()} 提供数据
     */
    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * 客户端收到方块实体数据包后刷新模型数据。
     *
     * <p>{@code super.onDataPacket} 只做 NBT 反序列化；不主动通知
     * {@code ModelDataManager} 的话，区块网格会一直用旧数据（表现为外观不更新）。</p>
     *
     * @param net 网络连接
     * @param pkt 方块实体数据包
     */
    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt) {
        super.onDataPacket(net, pkt);
        requestModelDataUpdate();
    }
}
