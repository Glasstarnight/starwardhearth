package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.item.FlavorCrystalItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 创造模式物品栏里的「风味结晶」条目（客户端专属）。
 *
 * <p><b>为什么单独放客户端</b>：联机时 {@link FlavorRegistry} 只装了客户端自己 jar 内置的风味，
 * 服务器 {@code world/datapacks} 里新增的风味不在里面；而服务端登录时下发的
 * {@link ClientFlavorDefinitions} 才是「这台服务器此刻真实拥有的全部风味」。两边合并后
 * 创造栏才能既列出内置风味（单人 / 主菜单也有），又列出服务器独有的风味。</p>
 *
 * <p>顺序固定为：先内置（{@link FlavorRegistry} 按 ID 排过序），再补下发里多出来的那些；
 * 用 {@link LinkedHashSet} 去重，避免两边都有的风味出现两枚。</p>
 */
public final class CreativeFlavorCrystals {

    /** 工具类，禁止实例化。 */
    private CreativeFlavorCrystals() {
    }

    /**
     * 把全部已知风味各生成一枚结晶，按稳定顺序投进创造栏。
     *
     * @param output 创造栏输出（{@code displayItems} 的第二个参数）
     */
    public static void addTo(CreativeModeTab.Output output) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (FlavorType flavor : FlavorRegistry.all()) {
            ids.add(flavor.id());
        }
        // 服务器下发、但本地没有定义的风味（整合包 / 服务器数据包新增的那些）
        ids.addAll(ClientFlavorDefinitions.all().keySet());
        for (ResourceLocation id : ids) {
            output.accept(FlavorCrystalItem.create(id));
        }
    }
}
