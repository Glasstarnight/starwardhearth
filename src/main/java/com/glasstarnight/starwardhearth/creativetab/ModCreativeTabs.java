package com.glasstarnight.starwardhearth.creativetab;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.item.StargazingMirrorItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的创造模式物品栏注册类。
 *
 * <p>创建专属栏位“星引遥乡”，把本模组的物品集中展示；主类只调用
 * {@link #register(IEventBus)}，符合“模块化注册”规范。</p>
 */
public final class ModCreativeTabs {

    /** 创造模式栏位延迟注册器。 */
    private static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, StarwardHearth.MOD_ID);

    /**
     * 模组专属栏位。
     *
     * <p>图标暂时使用星引之钥；栏位内容在 {@code displayItems} 中统一添加，
     * 以后新增物品只需要在这里补一行。</p>
     */
    public static final RegistryObject<CreativeModeTab> STARWARD_HEARTH_TAB =
            CREATIVE_MODE_TABS.register("starward_hearth", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.starwardhearth"))
                    .icon(() -> new ItemStack(ModItems.STAR_KEY.get()))
                    .displayItems((parameters, output) -> {
                        // 激活物品
                        output.accept(ModItems.STAR_KEY.get());
                        // 观星镜：绑定一台星引后右键即传送（充能靠工作台回炉）
                        // 创造栏给的是满充能版本，省得刚拿到手就"没电"看不出功能
                        output.accept(fullMirror());
                        // 控制器方块
                        output.accept(ModItems.STAR_CORE_ITEM.get());
                        // 风味材料
                        output.accept(ModItems.RESONANCE_DUST.get());
                        // 风味洗剂：褪星露，取下风味用
                        output.accept(ModItems.FLAVOR_DEW.get());
                        // 风味结晶：空白件 + 每种已知风味各一枚，方便创造模式直接测试贴回。
                        // 联机时服务器数据包新增的风味只能从下发里拿到，所以走客户端辅助类合并
                        // （内置索引 + 服务端下发），此处用 DistExecutor 隔开，专用服务器不加载客户端类。
                        output.accept(ModItems.FLAVOR_CRYSTAL.get());
                        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                                () -> () -> com.glasstarnight.starwardhearth.client.CreativeFlavorCrystals.addTo(output));
                        // 流星坠落产物
                        output.accept(ModItems.STAR_DUST.get());
                        output.accept(ModItems.FALLEN_STAR_CLUSTER.get());
                        // 结构搜索设备
                        output.accept(ModItems.ASTROLABE_ITEM.get());
                        // 常加载区块设备：放下即强制加载所在区块，拆掉即撤销
                        output.accept(ModItems.STAR_ANCHOR_ITEM.get());
                        // 教程书（丢书后仍可用合成 / 命令补）
                        output.accept(ModItems.GUIDE_BOOK.get());
                    })
                    .build());

    /** 工具类，禁止实例化。 */
    private ModCreativeTabs() {
    }

    /**
     * 创造栏用的满充能观星镜（尚未绑定星引，玩家自己蹲下右键绑）。
     *
     * <p>创造栏里直接塞「0 充能」的空镜会让玩家以为物品坏了，这里给满的那一面；
     * 生存合成同样会在 {@code onCraftedBy} 时充满。</p>
     *
     * @return 满充能的观星镜
     */
    private static ItemStack fullMirror() {
        ItemStack stack = new ItemStack(ModItems.STARGAZING_MIRROR.get());
        StargazingMirrorItem.setCharge(stack, StargazingMirrorItem.maxCharge());
        return stack;
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        CREATIVE_MODE_TABS.register(modEventBus);
    }
}
