package com.glasstarnight.starwardhearth.domain;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.flavor.DomainAttributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 风味「领域内玩家属性」的服务端管理器：移动速度 / 附赠护甲 / 幸运。
 *
 * <p><b>为什么用属性修饰符而不是药水效果</b>：移速有原版效果（{@code speed}），但护甲与幸运
 * 没有对应的「可叠加、可按领域收回」的效果；而这三项在原版属性表里都有，用临时的
 * {@link AttributeModifier} 是唯一既不碰 Mixin、又不写死数值的办法。</p>
 *
 * <p><b>生命周期是「每秒重算」</b>：{@code DomainEffectHandler} 每秒对在线玩家调一次
 * {@link #tick(ServerPlayer, DomainAttributes)}；不在领域里时传 {@code null}，把三个修饰符
 * 全部摘掉。死亡重生 / 换维度会重建属性实例（我们加的修饰符随之消失），下一轮 tick 自动补回——
 * 这正是复用 {@link DomainFlightService}「不维护状态、每轮幂等」思路的原因。</p>
 *
 * <p><b>为什么不需要「已授权集合」</b>：修饰符是按固定 UUID 找自己的那一份，移除时不会
 * 误伤别的模组；而且判断「该不该有」完全由这一轮传进来的值决定，没有“我们发出去的”与
 * “玩家自己有的”之分。</p>
 *
 * <p><b>只有移动速度有玩法上限</b>（{@code 0.5~2.0}，{@link
 * com.glasstarnight.starwardhearth.flavor.DomainAttributes} 构造器负责夹）；护甲 / 幸运不设上限，
 * 靠 {@code int} 本身防溢出，与「数量型原语不设玩法上限」同一口径。速度用
 * {@code MULTIPLY_TOTAL}（1.2 倍写 0.2），护甲 / 幸运用 {@code ADDITION}。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DomainAttributeService {

    /** 移动速度修饰符的身份（固定 UUID，保证只摘自己那份）。 */
    private static final UUID SPEED_ID = UUID.fromString("2b6f1c4e-8a3d-4c7b-9e51-6f0d2a8c4b11");

    /** 附赠护甲修饰符的身份。 */
    private static final UUID ARMOR_ID = UUID.fromString("2b6f1c4e-8a3d-4c7b-9e51-6f0d2a8c4b12");

    /** 幸运修饰符的身份。 */
    private static final UUID LUCK_ID = UUID.fromString("2b6f1c4e-8a3d-4c7b-9e51-6f0d2a8c4b13");

    /** 工具类，禁止实例化。 */
    private DomainAttributeService() {
    }

    /**
     * 每秒对一名在线玩家刷新一次领域属性。
     *
     * @param player     在线玩家
     * @param attributes 当前所在领域的属性；{@code null} = 不在领域里，全部摘掉
     */
    public static void tick(ServerPlayer player, @Nullable DomainAttributes attributes) {
        double speed = attributes == null ? 1.0D : attributes.speed();
        int armor = attributes == null ? 0 : attributes.armor();
        int luck = attributes == null ? 0 : attributes.luck();
        // MULTIPLY_TOTAL 的 amount 是「总倍率的增量」：1.2 倍写 0.2
        apply(player, Attributes.MOVEMENT_SPEED, SPEED_ID, "starwardhearth:domain_speed",
                speed - 1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);
        apply(player, Attributes.ARMOR, ARMOR_ID, "starwardhearth:domain_armor",
                armor, AttributeModifier.Operation.ADDITION);
        apply(player, Attributes.LUCK, LUCK_ID, "starwardhearth:domain_luck",
                luck, AttributeModifier.Operation.ADDITION);
    }

    /**
     * 摘掉一名玩家的全部领域属性（换维度 / 退出时用，避免缓存下来的人为“还在领域里”）。
     *
     * @param player 在线玩家
     */
    public static void clear(ServerPlayer player) {
        tick(player, null);
    }

    /**
     * 幂等地设置一个修饰符：值为 0 时移除，值变了才重建，值没变时不动。
     *
     * @param player    在线玩家
     * @param attribute 属性
     * @param id        修饰符身份
     * @param name      修饰符名
     * @param amount    数值（0 = 移除）
     * @param operation 运算方式
     */
    private static void apply(ServerPlayer player, Attribute attribute, UUID id, String name,
                              double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (amount == 0.0D) {
            if (existing != null) {
                instance.removeModifier(id);
            }
            return;
        }
        if (existing != null && existing.getAmount() == amount
                && existing.getOperation() == operation) {
            return;
        }
        if (existing != null) {
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    /**
     * 玩家退出时摘掉修饰符（实体本身会销毁，这里只是让缓存不留痕）。
     *
     * @param event 玩家退出事件
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clear(player);
        }
    }

    /**
     * 服务器停止时不再持有任何玩家引用。
     *
     * <p>本类没有静态集合，这个方法只是占位说明「这里没有需要清理的状态」；
     * 保留订阅是为了与 {@link DomainFlightService} 的清理时机对称，日后加缓存时不会忘。</p>
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
    }
}
