package com.glasstarnight.starwardhearth.teleport;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.glasstarnight.starwardhearth.item.StargazingMirrorItem;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 观星镜的服务端权威入口。
 *
 * <p><b>它不是第二条传送链路</b>：校验完绑定 / 充能 / 冷却之后，真正把人送过去的仍然是
 * {@link StarTeleportHandler#travel}——与观星长按共用同一份实物校验、落点搜索、规范判定
 * 与音效粒子广播。两条入口的区别只有两处，都写在这个方法里：</p>
 * <ol>
 *     <li><b>不要求站在星核上</b>：镜子的意义就是「不用先跑回星核」，所以这里不读
 *         {@code stargazing.teleport.requireStandingOnCore}；但 {@code travel} 仍会
 *         {@code findStandingCore}：玩家若正好站在另一台星核上，出发端照样参与规范判定
 *         （见 {@link StarTeleportHandler#travel}）；</li>
 *     <li><b>不叠加星核风味的传送费用</b>：镜子自己的充能就是费用，再收一次星核的 toll
 *         会让玩家觉得「用了镜子还要付钱」。</li>
 * </ol>
 *
 * <p><b>先检查、后扣除</b>：与 {@link TeleportToll} 同一套哲学——任何一步失败都不扣充能、
 * 不进冷却，只有 {@code travel} 真的返回成功之后才结算。</p>
 */
public final class AstralMirrorTeleport {

    /** 日志记录器：排查「为什么这面镜子传不走」时看拒绝在哪一步。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private AstralMirrorTeleport() {
    }

    /**
     * 蓄力前的**预检**：返回挡住这一次使用的提示，全部通过时返回 {@code null}。
     *
     * <p>与 {@link #attempt} 共用同一份判定，避免「蓄力前说能用、蓄满后说不能用」的漂移；
     * 客户端也调它，好在按住右键之前就把明显用不了的情况挡下来（不进入蓄力状态）。</p>
     *
     * @param player 使用镜子的玩家（客户端也调）
     * @param stack  手里的镜子
     * @return 需要提示的原因；可以传送时返回 {@code null}
     */
    @Nullable
    public static TeleportFailure failureMessage(Player player, ItemStack stack) {
        // 开关：镜子有自己的总开关，也受观星传送总开关约束（关掉观星传送时镜子同样失效，
        // 否则它就成了绕过服规的后门）
        TeleportFailure failure = TeleportGate.checkEnabled(Config.mirrorEnabled, TeleportFailure.MIRROR_DISABLED);
        if (failure != null) {
            return failure;
        }
        failure = TeleportGate.checkEnabled(Config.stargazingEnabled, TeleportFailure.MIRROR_GAZING_DISABLED);
        if (failure != null) {
            return failure;
        }
        // 冷却：服务端那份才是权威的（客户端那份只负责画遮罩）
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return TeleportFailure.MIRROR_COOLDOWN;
        }
        if (!StargazingMirrorItem.isBound(stack)) {
            return TeleportFailure.MIRROR_UNBOUND;
        }
        // 充能：先看够不够，扣在传送成功之后
        int cost = Math.max(0, Config.mirrorChargeCostPerUse);
        if (cost > 0 && StargazingMirrorItem.charge(stack) < cost) {
            return TeleportFailure.mirrorEmpty(StargazingMirrorItem.maxCharge());
        }
        return null;
    }

    /**
     * 处理一次「用观星镜传送」的请求。
     *
     * @param player 使用镜子的服务端玩家
     * @param stack  手里的镜子
     */
    public static void attempt(ServerPlayer player, ItemStack stack) {
        // 开关 / 冷却 / 绑定 / 充能：与蓄力前的预检同一份判定（见 failureMessage）
        TeleportFailure failure = failureMessage(player, stack);
        if (failure != null) {
            failure.send(player);
            return;
        }

        UUID starId = StargazingMirrorItem.boundStarId(stack);
        ResourceLocation boundDimension = StargazingMirrorItem.boundDimension(stack);
        if (starId == null || boundDimension == null) {
            // failureMessage 已经覆盖，这里只是把类型收窄，正常走不到
            TeleportFailure.MIRROR_UNBOUND.send(player);
            return;
        }

        int cost = Math.max(0, Config.mirrorChargeCostPerUse);
        int charge = StargazingMirrorItem.charge(stack);

        MinecraftServer server = player.getServer();
        ServerLevel targetLevel = server == null ? null : StarTeleportHandler.resolveLevel(server, boundDimension);
        if (targetLevel == null) {
            // 维度被模组移除 / 尚未初始化：绑定时的那个世界此刻不存在
            TeleportFailure.MIRROR_LOST.send(player);
            return;
        }

        ServerLevel originLevel = player.serverLevel();
        boolean crossDimension = targetLevel != originLevel;
        failure = TeleportGate.checkCrossDimension(crossDimension, Config.teleportCrossDimensionEnabled,
                TeleportFailure.MIRROR_CROSS_DIMENSION_DENIED);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 身份查询：byId 回答「它此刻在哪」，不回答「它在哪个世界」，所以还要用绑定维度反查一次。
        // 两条都通过才算这颗星仍在原地等你——星核被搬走 / 拆掉重建 / 被精准采集带去别的维度，
        // 都会在这里断掉，而不是把人送进一块空地。
        StarRegistryData registry = StarRegistryData.get(originLevel);
        StarEntry entry = registry.byId(starId);
        if (entry == null) {
            TeleportFailure.MIRROR_LOST.send(player);
            return;
        }
        StarEntry inBoundDimension = registry.star(boundDimension, entry.pos());
        if (inBoundDimension == null || !inBoundDimension.id().equals(starId)) {
            TeleportFailure.MIRROR_LOST.send(player);
            return;
        }
        StarKey target = new StarKey(starId, boundDimension, entry.pos());

        // 可见性与个人视图：绑定时已经校验过一次，但星引的公有 / 私有、以及自己后来是否
        // 把它灰显，都可能在绑定之后变化——传送前再核一次，与服务端长按链路一致
        UUID playerId = player.getGameProfile().getId();
        boolean discovered = registry.hasDiscovered(playerId, starId);
        if (!inBoundDimension.isVisibleTo(playerId.toString(), player.getGameProfile().getName(), discovered)) {
            TeleportFailure.MIRROR_INVISIBLE.send(player);
            return;
        }
        if (registry.isIgnored(playerId, starId)) {
            TeleportFailure.MIRROR_IGNORED.send(player);
            return;
        }

        // 已经站在目标星核上：不传送、不扣充能（否则玩家原地消耗一层，还以为坏了）
        BlockPos standingCore = StarTeleportHandler.findStandingCore(player);
        failure = TeleportGate.checkSameCore(
                !crossDimension && target.pos().equals(standingCore), TeleportFailure.MIRROR_SAME_CORE);
        if (failure != null) {
            failure.send(player);
            return;
        }

        // 交给公共骨架：不强制站桩（standingCore 仍由 travel 现查，出发端若正站在星核上照样参与规范判定）、
        // 不收星核风味的传送费用；失谐判定按镜子自己的开关（默认参与）
        BlockPos fromPos = player.blockPosition();
        if (!StarTeleportHandler.travel(player, targetLevel, target, inBoundDimension, false,
                Config.mirrorDissonanceEnabled, StarwardHearthEvents.StarTeleportCompleted.Kind.MIRROR)) {
            // travel 内已经给过失败原因；这里什么都不扣
            return;
        }

        // 成功之后才结算：扣充能 → 可能需要销毁 → 进冷却
        int remaining = charge - cost;
        StargazingMirrorItem.setCharge(stack, Math.max(0, remaining));
        if (cost > 0 && remaining <= 0 && Config.mirrorBreakOnEmpty) {
            // 充能耗尽：按配置销毁（玩家手里那个堆叠，stacksTo(1) 所以等价于整面镜子没了）
            stack.shrink(1);
            TeleportFailure.MIRROR_SHATTERED.send(player);
        }
        StargazingMirrorItem.startCooldown(player, stack);
        // 扣充能 / 销毁只改了服务端那份 NBT，必须把这一格重发给客户端，
        // 否则充能条与 tooltip 会停在旧值（原版不会自动同步背包物品的 NBT 变化）
        player.inventoryMenu.broadcastChanges();

        LOGGER.debug("[StarwardHearth] 观星镜传送：{} → {}（充能 {} → {}，跨维度 {}）",
                player.getGameProfile().getName(), target, charge, Math.max(0, remaining),
                crossDimension ? "是" : "否");
        // 对外只读通知：放在扣充能 / 销毁 / 冷却之后，监听者看到的是镜子已结算的状态
        TeleportCompletion.postCompleted(player, StarwardHearthEvents.StarTeleportCompleted.Kind.MIRROR,
                originLevel, fromPos, targetLevel, starId);
    }
}
