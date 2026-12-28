import com.glasstarnight.starwardhearth.bridge.FlavorBuiltins;

/**
 * 纯逻辑自测入口：按域拆成四个 Check 类，这里只负责跑并汇总。
 *
 * <p>拆分原因：单文件 700+ 行时，一个测试方法抛异常（NPE / 越界，不是断言失败）
 * 会中断后面所有域的断言，看到的 PASS/FAIL 会失真；按域拆开后单点故障范围缩小，
 * 改某个域也不必翻整个文件。</p>
 *
 * <p>覆盖范围按「写错不会编译报错、只会静默失效」这条线挑选：
 * 数值合并的夹取与饱和、三态语义、结构朝向的 8 个变换、净结果字段清单、
 * 网络包的 encode → decode 往返。手感 / 渲染 / 时序不在这里，见 ProjectNote「改完跑什么」。</p>
 *
 * <ul>
 *   <li>{@link FlavorCheck}：限值 / 合并策略 / 风味 NBT 编解码</li>
 *   <li>{@link DomainCheck}：领域几何</li>
 *   <li>{@link StructureCheck}：结构朝向变换</li>
 *   <li>{@link NetworkCheck}：净结果清单 / 三个网络包往返 / 旧协议位标志解码</li>
 *   <li>{@link TeleportCheck}：观星传送分流（本人引路星 / 普通星核 / 身份不匹配）/ 三入口共用前置判定与失败参数 / 封闭顶层维度的触地脚部上限</li>
 *   <li>{@link RegistryCheck}：星引注册表存档往返（档案 / 个人视图 / 旧格式坐标）/ 可传送星数口径</li>
 *   <li>{@link BreakCheck}：星核破坏权限（豁免 / 无关方块 / 无主 / 拥有者）</li>
 *   <li>{@link MeteorShowerCheck}：流星雨天象层（时间窗位置 / 跨午夜 / 每夜掷骰 / 雨窗裁剪）</li>
 *   <li>{@link MeteorFlightCheck}：流星飞行寿命（按路径算 / 兜底 600 / 覆盖最长配置）</li>
 *   <li>{@link SearchCheck}：占星仪圆心网格 / 轴向偏移 / 采样高度层（SearchGrid）</li>
 *   <li>{@link SearchBudgetCheck}：占星仪搜索预算 / 自适应 / 熔断 / ETA / 剪枝（SearchBudget）</li>
 *   <li>{@link SearchGateCheck}：占星仪请求校验链 / 阶段顺序 / 短路 / 状态码映射 / 拒绝提示参数（SearchGate）</li>
 *   <li>{@link SearchAlgorithmCheck}：搜索算法配置选择 / 无效配置回退 / 目标类型过滤 / 注册表拒绝项</li>
 *   <li>{@link ClientUiCheck}：占星仪目录排序过滤 / 列表命中滚动 / 悬停框行布局（纯计算）</li>
 *   <li>{@link HoverNetCheck}：悬停框净结果展示表（段落过滤 / 表顺序 / 颜色）</li>
 *   <li>{@link HoverRenderCheck}：悬停框绘制调度（记录型绘制接口：坐标 / 颜色 / 文本 / 折叠）</li>
 *   <li>{@link AstrolabeScreenCheck}：占星仪主布局 / 任务状态迁移 / 历史过滤与插入 / 路径美化</li>
 *   <li>{@link AstrolabeRenderCheck}：占星仪绘制调度（记录型绘制接口：坐标 / 颜色 / 文本 / 滚动条 / tooltip）</li>
 *   <li>{@link AstrolabeInputCheck}：占星仪输入与按钮状态决策（搜索动作 / 点击分发 / 滚轮命中 / 居中滚动 / 控件状态组合）</li>
 *   <li>{@link DragScrollCheck}：列表按住拖动滚动（阈值 / 像素与行方向 / 夹取 / 松开与取消）</li>
 *   <li>{@link ScrollbarCheck}：可拖动滚动条（几何 / 滑块尺寸 / 命中热区 / 抓取偏移 / 滑块 → 滚动量）</li>
 *   <li>{@link AstrolabeControlsCheck}：占星仪原版控件矩形 / 按钮文案键 / 最近结果键 / 显示名翻译键回退</li>
 *   <li>{@link StructurePreviewHudCheck}：结构预览材料 HUD 绘制调度（记录型绘制接口：框 / 标题 / 状态 / 进度条 / 展开行）</li>
 *   <li>{@link ConfigLayoutCheck}：配置界面行布局（行高 / 展开收起 / 警告行 / 嵌套栏目 / 分组小标题 / 内容总高）</li>
 *   <li>{@link ConfigInputCheck}：配置界面交互与滚动（内容区判定 / 滚动夹取 / 屏外可见性 / 坐标换算 / 悬停行 / 栏目标题命中）</li>
 *   <li>{@link ConfigRenderCheck}：配置界面绘制调度（记录型绘制接口：截断 / 折叠箭头 / 行 / 滚动条 / 标题与底板 / tooltip 折行）</li>
 *   <li>{@link GuideBookLayoutCheck}：星引手记布局与导航（面板 / 分栏 / 章按钮格子 / 命中 / 滚动夹取 / 当前节可见）</li>
 *   <li>{@link GuideBookNavigationCheck}：星引手记导航与视图（节拍平 / 目录行 / 章内翻节 / 滚轮落栏 / 功能关闭替换）</li>
 *   <li>{@link GuideBookRenderCheck}：星引手记绘制调度（薄绘制接口：面板 / 首页 / 侧栏 / 正文 / 底栏 / 滚动条 / tooltip）</li>
 *   <li>{@link GuideBookPlaceholderCheck}：星引手记占位符纯逻辑（占位语法 / 未知键兜底 / 替换转义 / 数字与时刻格式）</li>
 *   <li>{@link GuideBookBlocksCheck}：星引手记内容块排版几何（物品格列数 / 格位 / 块高 / 步骤缩进 / 参数表分宽）</li>
 *   <li>{@link GuideBookWrapCheck}：星引手记折行（汉字逐字可断 / 西文按词 / 超长词硬切 / 空行保留）</li>
 *   <li>{@link DomainBoundsMathCheck}：星引领域边界提示纯计算（余量 / 阈值 / 平滑强度 / 竖直占比 / 飞行权重 / 粒子数 / 颜色）</li>
 *   <li>{@link ConfigValuesCheck}：配置数值控件换算与输入解析（滑条比例 / 吸附 / 取整 / 格式化 / 输入过滤与夹取）</li>
 *   <li>{@link StarColorAutoCheck}：未单独配置维度的自动取色（同模组同色 / 结果稳定 / 夜空亮度）</li>
 *   <li>{@link ActivationDimensionCheck}：星引激活维度限制（白名单 / 黑名单优先级 / 解析容错）</li>
 *   <li>{@link PlayerStatsCheck}：原版统计的风味等级换算（附加 / 升级 / 剥离口径边界）</li>
 *   <li>{@link StabilityCheck}：星引稳定度（初始值 / 伤害扣减 / 自然恢复与雪崩 / 材料修复 / 关闭锁存 / NBT）</li>
 * </ul>
 */
public final class SelftestMain {

    private SelftestMain() {
    }

    public static void main(String[] args) {
        // 模拟主模组启动：内置原语来源先注入注册表，后续按 type 解析内置原语才可用
        FlavorBuiltins.install();
        FlavorCheck.run();
        DomainCheck.run();
        StructureCheck.run();
        NetworkCheck.run();
        TeleportCheck.run();
        RegistryCheck.run();
        BreakCheck.run();
        MeteorShowerCheck.run();
        MeteorFlightCheck.run();
        SearchCheck.run();
        SearchBudgetCheck.run();
        SearchGateCheck.run();
        SearchAlgorithmCheck.run();
        ClientUiCheck.run();
        HoverNetCheck.run();
        HoverRenderCheck.run();
        AstrolabeScreenCheck.run();
        AstrolabeRenderCheck.run();
        AstrolabeInputCheck.run();
        DragScrollCheck.run();
        ScrollbarCheck.run();
        AstrolabeControlsCheck.run();
        StructurePreviewHudCheck.run();
        ConfigLayoutCheck.run();
        ConfigInputCheck.run();
        ConfigRenderCheck.run();
        GuideBookLayoutCheck.run();
        GuideBookNavigationCheck.run();
        GuideBookRenderCheck.run();
        GuideBookPlaceholderCheck.run();
        GuideBookBlocksCheck.run();
        GuideBookWrapCheck.run();
        DomainBoundsMathCheck.run();
        ConfigValuesCheck.run();
        StarColorAutoCheck.run();
        ActivationDimensionCheck.run();
        PlayerStatsCheck.run();
        StabilityCheck.run();
        System.exit(Check.finish() == 0 ? 0 : 1);
    }
}
