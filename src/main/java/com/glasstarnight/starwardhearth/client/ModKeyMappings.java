package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 模组的按键绑定（仅客户端）。
 *
 * <p>目前只有一个：<b>K</b>（可在“选项 → 控制 → 按键绑定 → 星引遥乡”里改）打开配置界面。
 * 这是没有第三方配置库时的标准做法——把入口交给原版按键系统，玩家自己解决键位冲突。</p>
 *
 * <p>实际处理按键的地方在 {@link ConfigKeyHandler}：这里只负责注册，不做任何逻辑，
 * 避免把“注册”和“运行期行为”混在一个类里。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModKeyMappings
{
    /** 打开配置界面（默认 K 键）。 */
    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
            "key.starwardhearth.open_config",
            GLFW.GLFW_KEY_K,
            "key.categories.starwardhearth");

    /**
     * 观星时忽略 / 取消忽略准星指着的星（默认 I 键）。
     *
     * <p>观星模式里左键（长按传送）、右键（切星维度）、蹲下（退出）都被占满，
     * 所以“个人忽略”只能走键盘。只在准星指着一颗星时生效，其余时候按了不做任何事。</p>
     */
    public static final KeyMapping IGNORE_STAR = new KeyMapping(
            "key.starwardhearth.ignore_star",
            GLFW.GLFW_KEY_I,
            "key.categories.starwardhearth");

    /**
     * 观星时的星名修饰键（默认左 Ctrl）：按住时把当前星维度里所有星星的名字都显示出来，
     * 此时（多星维度下）右键切换星维度改为反向（上一个）。
     *
     * <p>默认用左 Ctrl，是因为观星要站在星核上、按着它不会移动，自然不会触发原版的
     * 疾跑语义；但 Ctrl 毕竟是原版疾跑键，所以单独注册成可改键的 KeyMapping，
     * 不想用 Ctrl 的玩家在“按键绑定 → 星引遥乡”里换掉即可。</p>
     */
    public static final KeyMapping STAR_NAMES = new KeyMapping(
            "key.starwardhearth.star_names",
            GLFW.GLFW_KEY_LEFT_CONTROL,
            "key.categories.starwardhearth");

    /** 工具类，禁止实例化。 */
    private ModKeyMappings()
    {
    }

    /**
     * 把键位注册进原版按键系统。
     *
     * @param event 键位注册事件（模组总线）
     */
    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event)
    {
        event.register(OPEN_CONFIG);
        event.register(IGNORE_STAR);
        event.register(STAR_NAMES);
    }
}
