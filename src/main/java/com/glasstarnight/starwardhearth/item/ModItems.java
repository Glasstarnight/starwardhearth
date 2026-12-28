package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的物品注册类。
 *
 * <p>所有物品都在这里通过 DeferredRegister 注册，主类只调用 {@link #register(IEventBus)}，
 * 以符合项目“模块化注册”的规范。</p>
 */
public final class ModItems {

    /** 物品延迟注册器，命名空间取自模组 ID。 */
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, StarwardHearth.MOD_ID);

    /**
     * 激活物品：星引之钥。
     *
     * <p>临时用它充当“激活物品”，手持右键控制器方块即可触发多方块结构判定；
     * 蹲下时它同时是**建造预览**的开关（见 {@link StarKeyItem}——原版“蹲下 + 手持物品”
     * 不会调用方块 {@code use}，所以预览入口必须放在物品的 {@code use} 里）。</p>
     */
    public static final RegistryObject<Item> STAR_KEY =
            ITEMS.register("star_key", () -> new StarKeyItem(new Item.Properties().stacksTo(1)));

    /**
     * 观星镜：把一台星引「装进背包」的传送道具（{@link StargazingMirrorItem}）。
     *
     * <p>蹲下 + 右键已激活星核绑定，之后右键即传送；每次传送消耗一层充能，
     * 充能由工作台的「镜子 + 一叠星尘」回炉配方补（{@code recipe/MirrorRechargeRecipe}）。
     * 绑定与充能都存在 NBT 里，因此不可堆叠。</p>
     *
     * <p>专属材质见 textures/item/stargazing_mirror.png（照作者参考图重画的**斜置胖五角星**：
     * 暖金星尘外框 + 中间一整面反光镜，整体**从左上角打光**——外框是一根管子，**整圈同一种
     * 暖金材质**（落星尘 / 星引之钥那一族），**亮暗边跟着光走**：受光的左上侧是奶金高光、
     * 背光的右下侧落进暖金族的暗面，框的内缘另有一道高光；镜面左上白亮、右下转深蓝；
     * **没有一圈死黑描边**（与 star_key / star_dust 同约定），二值 alpha），
     * 模型 models/item/stargazing_mirror.json 指向它；画法与配色见 drawing/draw_stargazing_mirror.py。</p>
     */
    public static final RegistryObject<Item> STARGAZING_MIRROR =
            ITEMS.register("stargazing_mirror",
                    () -> new StargazingMirrorItem(new Item.Properties().stacksTo(1)));

    /**
     * 星核方块对应的物品形式（{@link StarCoreItem}），用于放置控制器方块。
     *
     * <p>它除了放方块，还负责显示“这台星核携带的星星信息”（名字 / 创建者 / 公有私有），
     * 并在放置时剔除不该随物品走的运行时 NBT（激活状态与绝对坐标成员清单）。</p>
     */
    public static final RegistryObject<Item> STAR_CORE_ITEM =
            ITEMS.register("star_core", () -> new StarCoreItem(ModBlocks.STAR_CORE.get(), new Item.Properties()));

    /**
     * 落星尘：流星事件的基础产物。
     *
     * <p>来源有三：流星直接落地（未结成落星簇时）、流星击中玩家后、破坏落星簇。
     * 用途：星核 / 占星仪 / 共鸣粉尘 / 褪星露 / 星引手记的合成材料，
     * 另外<b>可作燃料</b>（800 tick，正好是煤炭的一半 = 烧 4 个物品，见
     * {@code event/StarDustFuelHandler}）。专属材质见 textures/item/star_dust.png，
     * 模型 models/item/star_dust.json 指向它（画法与配色见 ProjectNote 的材质说明）。</p>
     */
    public static final RegistryObject<Item> STAR_DUST =
            ITEMS.register("star_dust", () -> new Item(new Item.Properties()));

    /**
     * 共鸣粉尘：风味材料（数据包 {@code flavors/starlit_resonance.json} 的材料）。
     *
     * <p>把它丢到星核上方即可赋予「星空共鸣」：视为露天（正面）+ 被破坏后粉碎（负面）。
     * 物品本身没有任何右键 / 丢弃逻辑——风味附加的唯一入口是
     * {@code event/FlavorTossHandler}，所以这里只需要一个普通物品。</p>
     *
     * <p>专属材质见 textures/item/resonance_dust.png（2026-11-23 就位），
     * 模型 models/item/resonance_dust.json 的 layer0 已指向它。</p>
     */
    public static final RegistryObject<Item> RESONANCE_DUST =
            ITEMS.register("resonance_dust", () -> new Item(new Item.Properties()));

    /**
     * 落星簇的物品形式（普通 {@link BlockItem}）。
     *
     * <p>放置时由 {@code FallenStarClusterBlock#canSurvive} 校验「正下方必须是实心顶面」，
     * 不满足时物品不会消耗（原版 BlockItem 标准流程）。创造栏里也放一份，方便测试。</p>
     */
    public static final RegistryObject<Item> FALLEN_STAR_CLUSTER =
            ITEMS.register("fallen_star_cluster",
                    () -> new BlockItem(ModBlocks.FALLEN_STAR_CLUSTER.get(), new Item.Properties()));

    /**
     * 褪星露：把风味从星核上取下来的**洗剂**（玻璃瓶里的一滴星尘露）。
     *
     * <p>丢到星核上方，每 1 滴剥下最后附加的那种风味的 1 级，并弹出一枚
     * {@link #FLAVOR_CRYSTAL}。物品本身没有右键逻辑——取下与附加共用
     * {@code event/FlavorTossHandler} 的落地判定，所以这里只需要一个普通物品。</p>
     *
     * <p>专属材质见 textures/item/flavor_dew.png（原版玻璃瓶装着黄褪成绿的星尘露），
     * 模型 models/item/flavor_dew.json 的 layer0 指向它；
     * 配方见 {@code data/starwardhearth/recipes/flavor_dew.json}（1 玻璃瓶 + 1 落星尘）。</p>
     */
    public static final RegistryObject<Item> FLAVOR_DEW =
            ITEMS.register("flavor_dew", () -> new Item(new Item.Properties()));

    /**
     * 风味结晶：从星核上取下的一级风味，丢回星核上方即可重新贴回（见 {@link FlavorCrystalItem}）。
     *
     * <p>NBT 只存风味 ID、不存等级，所以同一种风味的结晶天然堆叠；1 枚 = 1 级。</p>
     */
    public static final RegistryObject<Item> FLAVOR_CRYSTAL =
            ITEMS.register("flavor_crystal",
                    () -> new FlavorCrystalItem(new Item.Properties().stacksTo(64)));

    /**
     * 占星仪的物品形式（普通 {@link BlockItem}）。
     *
     * <p>放置后右键打开结构搜索界面；物品本身没有额外逻辑，所有校验由服务端在
     * 右键占星仪时完成。</p>
     */
    public static final RegistryObject<Item> ASTROLABE_ITEM =
            ITEMS.register("astrolabe",
                    () -> new BlockItem(ModBlocks.ASTROLABE.get(), new Item.Properties()));

    /**
     * 星锚的物品形式（普通 {@link BlockItem}）。
     *
     * <p>放下即开始强制加载所在区块，拆掉即撤销；物品本身没有额外逻辑，也没有 NBT
     * ——这样精准采集搬走再放下时不会带着旧坐标的 ticket（新位置会重新申请）。</p>
     */
    public static final RegistryObject<Item> STAR_ANCHOR_ITEM =
            ITEMS.register("star_anchor",
                    () -> new BlockItem(ModBlocks.STAR_ANCHOR.get(), new Item.Properties()));

    /**
     * 星引手记：教程书（{@link GuideBookItem}）。
     *
     * <p>不可消耗、最大堆叠 1、无耐久；右键打开客户端界面，正文按语言读
     * {@code assets/starwardhearth/guide/<语言>/book.json}。专属图标为
     * {@code textures/item/guide_book.png}（外形照原版书、金 / 紫 / 粉配色），
     * 模型 {@code models/item/guide_book.json} 的 {@code layer0} 指向它。</p>
     *
     * <p>获取两路见 {@code guide/GuideBookService}：首次登录自动补发、1 本书 + 1 落星尘合成。</p>
     */
    public static final RegistryObject<Item> GUIDE_BOOK =
            ITEMS.register("guide_book",
                    () -> new GuideBookItem(new Item.Properties().stacksTo(1)));

    /** 工具类，禁止实例化。 */
    private ModItems() {
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
