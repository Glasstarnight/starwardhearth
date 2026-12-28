package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GameTest 的全局状态隔离工具：配置快照 / 恢复与当前维度星引注册表暂存 / 恢复。
 *
 * <p><b>为什么需要</b>：GameTest 在同一个服务端进程里并行启动多批测试，`Config` 的运行时值
 * 是全局静态字段，`StarRegistryData` 也是全局单一实例。测试如果只恢复自己记得的那几项，
 * 漏一项就会污染后续测试；复用存档时残留的星引还会改变领域索引的结果。原来每个测试各写
 * 一遍 previous 变量和 suspend / restore，既重复又容易漏。</p>
 *
 * <p><b>配置只恢复静态字段，不碰 spec</b>：GameTestServer 下 {@code Config.store} 本来就不写
 * spec / 磁盘（见 {@code Config#store}），静态字段就是运行时真相。这里用反射把全部
 * `public static` 非 final 字段抓一份、原样放回，不给测试增加新的写入入口。</p>
 */
final class GameTestIsolation {

    /** 工具类，禁止实例化。 */
    private GameTestIsolation() {
    }

    /**
     * 一次配置运行时状态快照（覆盖 `Config` 全部静态非 final 字段）。
     */
    static final class ConfigSnapshot {

        /** 字段 → 捕获时的值（保持字段声明顺序，恢复顺序稳定）。 */
        private final Map<Field, Object> values;

        /**
         * 构造快照。
         *
         * @param values 字段与值
         */
        private ConfigSnapshot(Map<Field, Object> values) {
            this.values = values;
        }

        /**
         * 抓取当前 `Config` 的全部运行时字段值。
         *
         * @return 快照
         */
        static ConfigSnapshot capture() {
            Map<Field, Object> values = new LinkedHashMap<>();
            for (Field field : Config.class.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (!Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers) || field.isSynthetic()) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    values.put(field, field.get(null));
                } catch (IllegalAccessException exception) {
                    throw new IllegalStateException("无法读取 Config 运行时字段 " + field.getName(), exception);
                }
            }
            return new ConfigSnapshot(values);
        }

        /**
         * 把所有运行时字段还原为捕获时的值（不写 spec / 磁盘）。
         */
        void restore() {
            for (Map.Entry<Field, Object> entry : this.values.entrySet()) {
                try {
                    entry.getKey().set(null, entry.getValue());
                } catch (IllegalAccessException exception) {
                    throw new IllegalStateException(
                            "无法恢复 Config 运行时字段 " + entry.getKey().getName(), exception);
                }
            }
            // 修复材料表是从 Config.stabilityRepairMaterials 解析出来的静态派生缓存：
            // 反射还原字段不会触发 Config setter，必须显式重建，否则后续测试会继续用
            // 本测试改过的规则表。
            StabilityRepairRules.replace(Config.stabilityRepairMaterials);
        }
    }

    /**
     * 当前维度星引注册表的暂存 / 恢复作用域（`try-with-resources` 或 finally 调 {@link #restore()}）。
     */
    static final class RegistryScope implements AutoCloseable {

        /** 星核所在维度。 */
        private final ServerLevel level;

        /** 暂存的原星引档案（按原顺序）。 */
        private final List<StarEntry> saved;

        /**
         * 构造作用域。
         *
         * @param level 维度
         * @param saved 原星引档案
         */
        private RegistryScope(ServerLevel level, List<StarEntry> saved) {
            this.level = level;
            this.saved = saved;
        }

        /**
         * 暂存并清空当前维度的全部活跃星引，返回退出时恢复用途的作用域。
         *
         * <p>只动当前维度，不碰其它维度；测试结束后按原档案、原坐标、原身份登记回去。</p>
         *
         * @param level 服务端维度
         * @return 作用域
         */
        static RegistryScope suspend(ServerLevel level) {
            StarRegistryData registry = StarRegistryData.get(level);
            List<StarEntry> saved = new ArrayList<>(registry.starsIn(level.dimension().location()));
            for (StarEntry entry : saved) {
                registry.remove(level, entry.pos());
            }
            return new RegistryScope(level, saved);
        }

        /**
         * 把暂存的星引档案原样登记回去；重复调用没有额外副作用（add 会去重）。
         */
        void restore() {
            StarRegistryData registry = StarRegistryData.get(this.level);
            for (StarEntry entry : this.saved) {
                registry.add(this.level, entry);
            }
        }

        @Override
        public void close() {
            restore();
        }
    }
}
