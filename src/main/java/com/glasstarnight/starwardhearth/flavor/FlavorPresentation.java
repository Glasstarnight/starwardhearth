package com.glasstarnight.starwardhearth.flavor;

import com.glasstarnight.starwardhearth.flavor.effect.ParticleSpec;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import com.glasstarnight.starwardhearth.flavor.effect.SoundSpec;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * 风味「表现面」的唯一播放器：在触发点放粒子、播音效。
 *
 * <p><b>为什么单独成类</b>：粒子 / 音效与「规则怎么算」无关，它是纯粹的观感输出。
 * 放在 {@code StarCoreBlock} 里会让那个已经很长的方法继续膨胀；放在各个原语里又会让
 * 效果类反过来依赖 {@code ServerLevel}。这里只做一件事：拿一份 {@link StarStats}，
 * 把当前触发点的表现播出去。</p>
 *
 * <p><b>全部走原版通道</b>：{@code ServerLevel#sendParticles} 与 {@code Level#playSound}，
 * 不需要任何客户端代码、不需要新网络包，也不会引入 Mixin。表现类原语能这么便宜，
 * 靠的就是这一点。</p>
 *
 * <p><b>触发点只做一次性</b>（激活 / 附加）：周期性表现要每 tick 扫描实体，是最容易卡服的
 * 写法；真要“持续特效”，应该走客户端渲染而不是服务端发包。</p>
 */
public final class FlavorPresentation {

    /** 表现层的排查日志：只在 debug 级别打，用来回答「这一下到底播没播」。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private FlavorPresentation() {
    }

    /**
     * 这份属性里有没有指定触发点的表现。
     *
     * <p>用来让「兜底反馈」让位：星核附加成功时原本无条件播一声紫水晶，
     * 而风味自带的 {@code attach} 音效与它同位置、同音色族，两个叠在一起时
     * 玩家听到的往往只是那一记固定的声音，误以为风味音效没生效。</p>
     *
     * @param stats   星核面属性
     * @param trigger 触发点
     * @return 至少有一条粒子或音效命中返回 {@code true}
     */
    public static boolean hasPresentation(StarStats stats, PresentationTrigger trigger) {
        if (stats == null || stats == StarStats.EMPTY) {
            return false;
        }
        for (ParticleSpec spec : stats.particles()) {
            if (spec.trigger() == trigger) {
                return true;
            }
        }
        for (SoundSpec spec : stats.sounds()) {
            if (spec.trigger() == trigger) {
                return true;
            }
        }
        return false;
    }

    /**
     * 播放某个触发点上的全部表现。
     *
     * @param level   星核所在的服务端维度
     * @param pos     星核坐标
     * @param stats   这台星核的星核面属性（没有风味时传 {@link StarStats#EMPTY} 即可）
     * @param trigger 当前触发点
     */
    public static void play(ServerLevel level, BlockPos pos, StarStats stats,
                            PresentationTrigger trigger) {
        if (stats == null || stats == StarStats.EMPTY) {
            return;
        }
        // 粒子：从星核**顶面**抬高 height 格再向四周扩散（不是从方块中心：星核常被祭坛结构
        // 包着，从中心起步的粒子会有一段埋在方块里，看起来像“没播”）
        int particleCount = 0;
        for (ParticleSpec spec : stats.particles()) {
            if (spec.trigger() != trigger) {
                continue;
            }
            ParticleType<?> type = ForgeRegistries.PARTICLE_TYPES.getValue(spec.particle());
            // 注册表里大多数原版粒子是 SimpleParticleType（实现了 ParticleOptions），
            // 自定义 ParticleType 不一定实现它；不实现就跳过，不抛异常
            if (!(type instanceof ParticleOptions options)) {
                continue;
            }
            level.sendParticles(options, pos.getX() + 0.5D, pos.getY() + 1.0D + spec.height(),
                    pos.getZ() + 0.5D, spec.count(), spec.radius(), spec.radius(), spec.radius(),
                    spec.speed());
            particleCount++;
        }
        // 音效：数据包删掉该音效时注册表查不到，静默跳过
        int soundCount = 0;
        for (SoundSpec spec : stats.sounds()) {
            if (spec.trigger() != trigger) {
                continue;
            }
            SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(spec.sound());
            if (sound == null) {
                continue;
            }
            level.playSound(null, pos, sound, SoundSource.BLOCKS, spec.volume(), spec.pitch());
            soundCount++;
        }
        // 只在真的播了东西时记一条 info：玩家反馈「没生效」时先看这里——
        // 有这行 = 服务端确实发出去了（问题在客户端可见性）；没有这行 = 触发点没对上、
        // 或者解析时就丢掉了（去查更早的 warn）。触发点全是一次性的，不会刷屏。
        if (particleCount > 0 || soundCount > 0) {
            LOGGER.info("[StarwardHearth] 风味表现 {} @ {}：粒子 {} 条 / 音效 {} 条",
                    trigger, pos, particleCount, soundCount);
        }
    }
}
