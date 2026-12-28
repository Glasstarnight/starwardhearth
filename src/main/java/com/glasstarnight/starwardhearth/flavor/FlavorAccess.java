package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * 风味操作的**权限判定与审计**入口。
 *
 * <p><b>为什么要有这一个类</b>：附加 / 取下 / 贴回原本各自在方法体里调一次
 * {@code canOperate}，权限知识散在三个调用点；以后新增“取下指定风味 / 重排 / 批量清理”
 * 之类的入口时，很容易漏掉其中一处。现在三处与命令入口都只问这里，加开关、加判定档位、
 * 改日志格式都只动这一个文件。</p>
 *
 * <p><b>审计为什么要记“被拒绝”</b>：被拒绝的越权尝试本身就是安全信号——只记成功的话，
 * 有人在反复试探时日志一片空白；只记失败的话，{@code flavor.ownerOnly} 关闭时第三方成功
 * 改了别人的星核同样查不到。所以两个方向都要留痕，但正常玩法（拥有者操作自己的星核）不记，
 * 免得每次贴风味都刷一条。</p>
 *
 * <p><b>日志走独立 logger</b>（{@code starwardhearth.flavor.access}）：项目约定 {@code info}
 * 只留开服一次性初始化，而审计必须在默认日志级别下可见。独立 logger 让服主可以单独把
 * 这一支调到 info、其余保持 warn，两边约定都不破坏。</p>
 *
 * <p><b>同一玩家 + 同一坐标 + 同一操作</b> 的审计按 5 秒（100 tick）节流，避免误触连点时
 * 刷屏；超过 256 条时刻清理一次过期项，长期运行不会缓慢增长。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlavorAccess {

    /** 审计日志：独立 logger 名，与主 logger 的 info 约定分开。 */
    private static final Logger AUDIT = LoggerFactory.getLogger(StarwardHearth.MOD_ID + ".flavor.access");

    /** 同一操作者 + 坐标 + 操作的审计间隔（tick）：100 tick = 5 秒，防连点刷屏。 */
    private static final long AUDIT_INTERVAL_TICKS = 100L;

    /** 审计节流表的条目上限：超过就顺手清一次过期项。 */
    private static final int MAX_AUDIT_ENTRIES = 256;

    /** 审计节流表：key = 操作者 + 坐标 + 操作，value = 上次记录的游戏刻。 */
    private static final Map<String, Long> LAST_AUDIT = new HashMap<>();

    /** 工具类，禁止实例化。 */
    private FlavorAccess() {
    }

    /**
     * 风味操作种类：写进审计日志，同时用于节流 key 的区分。
     */
    public enum Action {
        /** 附加 / 升级风味。 */
        ATTACH("附加"),
        /** 用褪星露取下风味。 */
        DETACH("取下"),
        /** 用风味结晶贴回。 */
        CRYSTAL("贴回"),
        /** 命令直接改写。 */
        COMMAND("命令改写");

        /** 日志里显示的中文动作名。 */
        private final String label;

        /**
         * 构造一种操作。
         *
         * @param label 中文动作名
         */
        Action(String label) {
            this.label = label;
        }

        /**
         * 取中文动作名。
         *
         * @return 动作名（日志用）
         */
        public String label() {
            return label;
        }
    }

    /**
     * 权限判定结果。
     */
    public enum Result {
        /** 有权限：操作者就是拥有者本人。 */
        ALLOWED,
        /** 放行，但不是“拥有者本人”：无主星核，或 {@code ownerOnly} 关闭时的第三方操作。 */
        ALLOWED_NO_OWNER,
        /** 拒绝：{@code ownerOnly} 开启，且操作者不是拥有者。 */
        DENIED_NOT_OWNER;

        /**
         * 是否允许继续执行。
         *
         * @return 允许返回 {@code true}
         */
        public boolean allowed() {
            return this != DENIED_NOT_OWNER;
        }
    }

    /**
     * 判定某个玩家能否对这台星核做指定风味操作，并按需写审计日志。
     *
     * <p>规则：</p>
     * <ul>
     *     <li>无主星核（发射器放置 / 命令 setblock / 极旧存档）一律放行并记一条日志——
     *         {@code ownerOnly} 打开后把这种星核锁死会让玩家连自己刚放的星核都改不了；</li>
     *     <li>{@code flavor.ownerOnly} 关闭：拥有者放行（不记），第三方放行并记一条
     *         “允许（操作者不是拥有者）”——这是事后追查“谁贴了粉碎”的唯一依据；</li>
     *     <li>{@code flavor.ownerOnly} 开启：非拥有者拒绝并记一条。</li>
     * </ul>
     *
     * @param core   目标星核
     * @param player 操作者
     * @param action 操作种类
     * @return 判定结果；非 {@link Result#ALLOWED} 时调用方负责给动作栏提示
     */
    public static Result check(StarCoreBlockEntity core, Player player, Action action) {
        if (!(core.getLevel() instanceof ServerLevel level)) {
            // 客户端不该走到这里；保守放行，避免把界面逻辑卡住
            return Result.ALLOWED;
        }
        String actorName = player.getGameProfile().getName();
        String actorKey = player.getUUID().toString();
        boolean unowned = core.getStarOwner().isEmpty() && core.getStarOwnerUuid().isEmpty();
        boolean owner = !unowned && core.isOwnedBy(actorKey, actorName);
        long gameTime = level.getGameTime();
        if (!Config.flavorOwnerOnly) {
            if (owner) {
                return Result.ALLOWED;
            }
            audit(level, core, actorName, actorKey, action,
                    unowned ? "允许（星核没有拥有者，按无主放行）"
                            : "允许（ownerOnly 关闭，操作者不是拥有者）",
                    gameTime);
            return Result.ALLOWED_NO_OWNER;
        }
        if (unowned) {
            audit(level, core, actorName, actorKey, action, "允许（星核没有拥有者，按无主放行）", gameTime);
            return Result.ALLOWED_NO_OWNER;
        }
        if (owner) {
            return Result.ALLOWED;
        }
        audit(level, core, actorName, actorKey, action, "拒绝（ownerOnly 开启，操作者不是拥有者）", gameTime);
        return Result.DENIED_NOT_OWNER;
    }

    /**
     * 命令入口的审计：命令不判 {@code ownerOnly}（权限等级已经约束过），只留一条“谁改了什么”。
     *
     * @param actor     执行命令的玩家；控制台执行时为 {@code null}
     * @param actorName 执行者名字（控制台为 “Server” 之类的文本名）
     * @param core      被改写的星核
     * @param flavorId  风味 ID
     * @param level     改写后的等级
     */
    public static void auditCommand(@Nullable Player actor, String actorName, StarCoreBlockEntity core,
                                    ResourceLocation flavorId, int level) {
        if (!(core.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        String actorKey = actor == null ? "command" : actor.getUUID().toString();
        audit(serverLevel, core, actorName, actorKey, Action.COMMAND,
                "命令改写 " + flavorId + " → Lv." + level, serverLevel.getGameTime());
    }

    /**
     * 写一条风味审计日志（带节流）。
     *
     * @param level     星核所在维度
     * @param core      星核
     * @param actorName 操作者名字
     * @param actorKey  操作者标识（UUID 或 {@code command}）
     * @param action    操作种类
     * @param verdict   判定文本（允许 / 拒绝及原因）
     * @param gameTime  当前游戏刻（节流与清理用）
     */
    private static void audit(ServerLevel level, StarCoreBlockEntity core, String actorName, String actorKey,
                              Action action, String verdict, long gameTime) {
        String key = actorKey + "|" + core.getBlockPos().asLong() + "|" + action.ordinal();
        Long last = LAST_AUDIT.get(key);
        if (last != null && gameTime - last < AUDIT_INTERVAL_TICKS) {
            // 同一玩家对同一台星核连点：只留第一条，避免日志被误触刷满
            return;
        }
        LAST_AUDIT.put(key, gameTime);
        if (LAST_AUDIT.size() > MAX_AUDIT_ENTRIES) {
            LAST_AUDIT.entrySet().removeIf(entry -> gameTime - entry.getValue() >= AUDIT_INTERVAL_TICKS);
        }
        AUDIT.info("[风味审计] {}：{} 对「{}」@ {} {} 执行 {}（拥有者={}，ownerOnly={}）",
                verdict, actorName, core.displayName().getString(),
                level.dimension().location(), core.getBlockPos().toShortString(), action.label(),
                ownerName(core), Config.flavorOwnerOnly);
    }

    /**
     * 取星核拥有者的名字，供日志显示。
     *
     * @param core 星核
     * @return 拥有者名；无主时返回“无”
     */
    private static String ownerName(StarCoreBlockEntity core) {
        String owner = core.getStarOwner();
        return owner.isEmpty() ? "无" : owner;
    }

    /**
     * 服务器停止：清空节流表（单人换存档时不该留下上个世界的时间戳）。
     *
     * @param event 服务器停止事件
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_AUDIT.clear();
    }
}
