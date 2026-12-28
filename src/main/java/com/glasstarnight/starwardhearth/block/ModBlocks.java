package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的方块注册类。
 *
 * <p>与物品注册一样，DeferredRegister 只在本类中出现，主类仅调用
 * {@link #register(IEventBus)}，遵循“模块化注册”规范。</p>
 */
public final class ModBlocks {

    /**
     * 抗爆值：与原版基岩同级（3,600,000）。
     *
     * <p>作为参照，原版抗性最高的黑曜石是 1200，而基岩用的就是 3,600,000。
     * 爆炸能否炸掉方块取决于“爆炸威力 ÷ 抗性”，该数量级远超任何原版爆炸
     * （TNT 4、苦力怕 3、末地水晶 6、凋灵 7 级威力），因此等价于“完全防爆”。</p>
     */
    private static final float EXPLOSION_RESISTANCE_INVULNERABLE = 3_600_000.0F;

    /** 方块延迟注册器，命名空间取自模组 ID。 */
    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, StarwardHearth.MOD_ID);

    /**
     * 星核：多方块结构的控制器方块。
     *
     * <p>材质暂时借用原版紫水晶块 / 紫水晶母岩（见 assets/starwardhearth/blockstates/star_core.json），
     * 等美术资源就绪后再替换。破坏工具以镐为最佳，由数据文件
     * {@code data/minecraft/tags/blocks/mineable/pickaxe.json} 声明，属性侧刻意
     * <b>不</b>调用 {@code requiresCorrectToolForDrops()}，因此用错工具也照常掉落自身。</p>
     */
    public static final RegistryObject<Block> STAR_CORE = BLOCKS.register("star_core",
            () -> new StarCoreBlock(starCoreProperties()));

    /**
     * 锁定成员方块：激活结构时替换成员方块（底座 / 立柱）的「物化」方块。
     *
     * <p>自身不可见（BER 画成原方块），但拥有防爆、不可推动等保护属性，且是本模组自己的
     * 方块，其它模组的转化机制默认不碰它。属性集中在 {@link #lockedMemberProperties()}。</p>
     */
    public static final RegistryObject<Block> LOCKED_MEMBER = BLOCKS.register("locked_member",
            () -> new LockedMemberBlock(lockedMemberProperties()));

    /**
     * 落星簇：流星落地后在撞击点结出的发光小簇。
     *
     * <p>落地结晶簇形态（多根收尖晶刺围成），常态发光 10 级，只能放在实心顶面上（下方支撑
     * 消失时像火把一样掉落）；破坏后掉落「落星尘」（见
     * {@code loot_tables/blocks/fallen_star_cluster.json}——这是对
     * 「方块默认掉落自身」约定的**有意覆盖**，需求明确产物是落星尘）。
     * 材质暂时借用原版紫水晶簇贴图（见 assets/starwardhearth/models/block/fallen_star_cluster.json），
     * 等美术资源就绪后再替换。</p>
     */
    public static final RegistryObject<Block> FALLEN_STAR_CLUSTER = BLOCKS.register("fallen_star_cluster",
            () -> new FallenStarClusterBlock(fallenStarClusterProperties()));

    /**
     * 占星仪：结构搜索的观测设备方块。
     *
     * <p>右键时向服务端请求打开搜索界面；它本身不持有等级，而是借用
     * {@code search.astrolabeRange} 内最近的已激活星引的等级。属性集中在
     * {@link #astrolabeProperties()}。</p>
     */
    public static final RegistryObject<Block> ASTROLABE = BLOCKS.register("astrolabe",
            () -> new AstrolabeBlock(astrolabeProperties()));

    /**
     * 星锚：让所在区块（可配置邻接范围）在没有玩家附近时也继续运行的常加载方块。
     *
     * <p>放下即生效，拆掉即撤销（见 {@link StarAnchorBlock}）；每台自己的启停与半径存在
     * 方块实体 NBT 里、右键打开界面改。ticket 的申请与撤销在 {@code chunk.StarAnchorTickets}，
     * 由 Forge 按方块坐标持久化，重启后自动恢复。</p>
     *
     * <p>模型是非立方体的阶梯石座 + 悬浮星核 + 倾斜金环（v5，见
     * assets/starwardhearth/models/block/star_anchor.json）；形状与属性的细节见
     * {@link #starAnchorProperties()}。</p>
     */
    public static final RegistryObject<Block> STAR_ANCHOR = BLOCKS.register("star_anchor",
            () -> new StarAnchorBlock(starAnchorProperties()));

    /** 工具类，禁止实例化。 */
    private ModBlocks() {
    }

    /**
     * 组装星核方块的完整属性表。
     *
     * <p>集中在一处声明，便于对照“需求 → 属性”逐条核对：</p>
     * <ul>
     *     <li>硬度 1.5（破坏时间基准，与紫水晶块同级）；</li>
     *     <li>完全防爆（见 {@link #EXPLOSION_RESISTANCE_INVULNERABLE}）；</li>
     *     <li>光照 7 / 15 随激活状态切换；</li>
     *     <li>不传导红石信号；</li>
     *     <li>不是合法生物出生点（怪物 / 动物都不刷）；</li>
     *     <li>活塞推不动、也无法被活塞破坏；</li>
     *     <li>最佳工具为镐、错误工具也掉落（由标签 + 未开启 requiresCorrectToolForDrops 共同实现）；</li>
     *     <li>兼容 Carry On：星核与锁定成员方块由 {@code compat.CarryOnCompat} 通过 IMC
     *         以「精确方块 ID」送入 Carry On 搬运黑名单（见该类注释：标签路线对 Carry On 1.20.1
     *         不可靠，故不走标签），无法被蹲下右键搬起。</li>
     * </ul>
     *
     * @return 星核方块属性
     */
    private static BlockBehaviour.Properties starCoreProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_PURPLE)
                // 硬度 1.5。注意 strength 会“顺便”把抗爆值也设成同一个数，
                // 因此下面必须紧跟一次 explosionResistance 覆盖它。
                .strength(1.5F)
                // 抗性：完全防爆
                .explosionResistance(EXPLOSION_RESISTANCE_INVULNERABLE)
                // 光照：未激活 7 级、激活后 15 级（函数体在 StarCoreBlock 里，与 ACTIVATED 同处）
                .lightLevel(StarCoreBlock::lightLevel)
                // 不传导红石信号：红石线不会把它当导体连接，也就无法借它跨方块送电
                // （谓词是 StatePredicate：(state, level, pos) -> boolean，恒 false 即“永不导电”）
                .isRedstoneConductor((state, level, pos) -> false)
                // 不允许生物生成：自然刷怪时这块方块不被视为合法出生点
                .isValidSpawn((state, level, pos, entityType) -> false)
                // 活塞推不动：它持有方块实体，且星引注册表按坐标记账，位移会让坐标与星星失联
                .pushReaction(PushReaction.BLOCK);
    }

    /**
     * 组装锁定成员方块的完整属性表。
     *
     * <p>锁定成员方块只承载「保护」职责，外观交给 BER 画成原方块，因此这里只关心：</p>
     * <ul>
     *     <li>完全防爆（与星核同级）；</li>
     *     <li>活塞推不动也拉不走（{@link PushReaction#BLOCK}，粘性活塞收缩时正常缩头、
     *         成员方块留原地）；</li>
     *     <li>硬度与星核一致（实际挖掘速度由 {@code LockedMemberBlock#getDestroyProgress}
     *         转发给原方块，掉落走原方块）；</li>
     *     <li>不遮挡光照（见下）；</li>
     *     <li>视线 / 窒息跟随原方块（见下）；</li>
     *     <li>兼容 Carry On：与星核一起由 {@code compat.CarryOnCompat} 通过 IMC 加入搬运黑名单，
     *         默认无法被蹲下右键搬起。</li>
     * </ul>
     *
     * @return 锁定成员方块属性
     */
    private static BlockBehaviour.Properties lockedMemberProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(1.5F)
                // 抗性：完全防爆（覆盖 strength 顺带设的抗爆值）
                .explosionResistance(EXPLOSION_RESISTANCE_INVULNERABLE)
                // 活塞推不动也拉不走：粘性活塞收缩时活塞头正常缩回、成员方块留原地
                .pushReaction(PushReaction.BLOCK)
                // 关键：不遮挡光照。锁定方块的方块实体（LockedMemberBlockEntity）所在格
                // 位于方块内部，若方块是「完整不透明方块」，光照无法进入，BER 收到的
                // packedLight（= LevelRenderer.getLightColor(level, 方块自身格)）恒为 0，
                // 成员方块就会被画成黑色。noOcclusion 让光穿透，packedLight 恢复正常，
                // BER 才能把原方块画成正常的亮度。
                .noOcclusion()
                // 视线 / 窒息跟随原方块：1.20.1 这两个判定是注册时定死的属性谓词，
                // 拿不到 state，只能在谓词里反查方块实体读原方块状态。
                // 不跟随的话，半砖 / 活板门周围第三人称相机会被「整块」顶开，
                // 玩家把眼睛探进上半台阶的空隙也会被当成窒息。
                // 读不到原方块（旧存档 / 客户端尚未同步）时按完整方块保守处理。
                .isViewBlocking((state, level, pos) -> LockedMemberBlock.isViewBlockingAt(level, pos))
                .isSuffocating((state, level, pos) -> LockedMemberBlock.isSuffocatingAt(level, pos));
    }

    /**
     * 组装落星簇方块的完整属性表。
     *
     * <ul>
     *     <li>非完整方块：无碰撞箱（玩家走过不挡路）+ 不遮挡光照（透光）；</li>
     *     <li>常态发光 10 级（需求：落星簇常态发光，亮度与灵魂火把 / 灵魂灯笼同级）；</li>
     *     <li>硬度 0.2（与树叶一致）、抗性 0（一炸就掉），且无需工具——
     *         实际手感是「一击即碎」，由 {@link FallenStarClusterBlock#getDestroyProgress}
     *         把挖掘进度恒设为 1.0 实现（只写硬度 0.2 的话空手要挖两下，达不到
     *         「像花草 / 火把一样一下被破坏」）；</li>
     *     <li>摩擦力不显式设置，保持原版默认值 0.6；</li>
     *     <li>不传导红石信号；不是合法生物出生点（不刷怪）；</li>
     *     <li>活塞推动时直接碎掉（{@link PushReaction#DESTROY}，花草同款——
     *         它不是实体方块，被推走没有意义）；</li>
     *     <li>音效借紫水晶簇（占位）；放置条件（实心顶面）、轮廓形状与「下方支撑消失
     *         就像火把一样掉落」的邻居变化处理都在 {@link FallenStarClusterBlock} 内实现。</li>
     * </ul>
     *
     * @return 落星簇方块属性
     */
    private static BlockBehaviour.Properties fallenStarClusterProperties() {
        return BlockBehaviour.Properties.of()
                // 地图颜色：黄色（与暖金色贴图对应）
                .mapColor(MapColor.COLOR_YELLOW)
                // 非完整方块：没有碰撞箱，也不遮挡光照（透光，光照才能照亮周围）
                .noCollission()
                .noOcclusion()
                // 常态发光：恒定 10 级光照（与灵魂火把 / 灵魂灯笼同级）
                .lightLevel(state -> 10)
                // 硬度与树叶一致（0.2），抗性 0（不防爆）；
                // 两参写法顺带把抗爆值设为 0，避免再单独覆盖一次
                .strength(0.2F, 0.0F)
                // 音效借原版紫水晶簇（占位，后续换专属音效时替换 SoundType 即可）
                .sound(SoundType.AMETHYST)
                // 不能传导红石信号：红石线不会把它当导体
                .isRedstoneConductor((state, level, pos) -> false)
                // 不允许生物生成：自然刷怪时这块方块不被视为合法出生点
                .isValidSpawn((state, level, pos, entityType) -> false)
                // 活塞推过来直接碎成掉落物（不掉落方块本身）
                .pushReaction(PushReaction.DESTROY);
    }

    /**
     * 组装占星仪的完整属性表。
     *
     * <ul>
     *     <li>硬度 2.0：比星核略难拆，但仍是普通工具节奏；</li>
     *     <li>抗性 6：能扛住苦力怕，但会被 TNT / 末地水晶炸掉——它是设备，不是结构核心；</li>
     *     <li>音效借紫水晶（占位）；</li>
     *     <li>活塞推不动：占星仪是“观测设备”，被推走会让玩家以为绑定失效（其实没有绑定，
     *         但保持设备稳定更符合直觉）；</li>
     *     <li>不是合法生物出生点，也不传导红石信号；</li>
     *     <li><b>非完整方块</b>：四脚支架只占格子的一部分（见 {@code AstrolabeBlock#SHAPE}），
     *         因此必须关掉遮挡（noOcclusion），否则相邻方块朝向它的面会被剔除、露出空洞；
     *         同时声明“不挡视线、不窒息”，让玩家贴着支架时视野与呼吸都正常。</li>
     * </ul>
     *
     * @return 占星仪方块属性
     */
    private static BlockBehaviour.Properties astrolabeProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_PURPLE)
                .strength(2.0F)
                // strength 会把抗爆顺带设成 2.0，这里覆盖成 6（苦力怕炸不坏，TNT 能）
                .explosionResistance(6.0F)
                .sound(SoundType.AMETHYST)
                .pushReaction(PushReaction.BLOCK)
                .isValidSpawn((state, level, pos, entityType) -> false)
                .isRedstoneConductor((state, level, pos) -> false)
                // 非完整方块三件套：不遮挡相邻面、不挡视线、不窒息
                .noOcclusion()
                .isViewBlocking((state, level, pos) -> false)
                .isSuffocating((state, level, pos) -> false);
    }

    /**
     * 组装星锚方块的完整属性表。
     *
     * <ul>
     *     <li>硬度 5、抗爆 1200：与黑曜石同级，TNT 与苦力怕都炸不掉——它背后挂着一串
     *         ticket，被炸掉时虽然会走 {@code onRemove} 正常撤销，但让玩家误以为「炸掉了
     *         加载还在」更麻烦，索性做成难拆的设备；</li>
     *     <li>音效借原版磁石（占位）；</li>
     *     <li>活塞推不动也拉不走：ticket 的 owner 是方块坐标，方块被推走会让加载范围
     *         跟着错位，甚至留下一个「方块早已不在原位」的孤儿 ticket；</li>
     *     <li>不是合法生物出生点，也不传导红石信号；</li>
     *     <li>非完整方块：模型有大量留空（星核悬空、金环空心），必须关掉遮挡，否则相邻
     *         方块朝向它的面会被剔除、露出透视空洞；形状由 {@code StarAnchorBlock#SHAPE}
     *         给出，同时关掉视线遮挡与窒息，免得模型空处照样挡相机 / 憋人。</li>
     * </ul>
     *
     * @return 星锚方块属性
     */
    private static BlockBehaviour.Properties starAnchorProperties() {
        return BlockBehaviour.Properties.of()
                // 地图颜色：金属灰（磁石观感）
                .mapColor(MapColor.METAL)
                // 硬度 5。注意 strength 会“顺便”把抗爆值也设成同一个数，
                // 因此下面必须紧跟一次 explosionResistance 覆盖它。
                .strength(5.0F)
                // 抗性：黑曜石级，TNT / 苦力怕 / 末地水晶都炸不掉
                .explosionResistance(1200.0F)
                // 音效借原版磁石（占位，后续换专属音效时替换 SoundType 即可）
                .sound(SoundType.LODESTONE)
                // 活塞推不动：ticket 按方块坐标记账，推走会让加载位置与该退出的位置都错
                .pushReaction(PushReaction.BLOCK)
                // 不允许生物生成：自然刷怪时这块方块不被视为合法出生点
                .isValidSpawn((state, level, pos, entityType) -> false)
                // 不传导红石信号
                .isRedstoneConductor((state, level, pos) -> false)
                // 非完整方块三件套：不遮挡相邻面、不挡视线、不窒息（形状见 StarAnchorBlock#SHAPE）
                .noOcclusion()
                .isViewBlocking((state, level, pos) -> false)
                .isSuffocating((state, level, pos) -> false);
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
