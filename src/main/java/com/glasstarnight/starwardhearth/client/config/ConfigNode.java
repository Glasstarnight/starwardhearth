package com.glasstarnight.starwardhearth.client.config;

/**
 * 配置界面内容树上的一个节点。
 *
 * <p>整棵内容树只有两种节点：</p>
 * <ul>
 *     <li>{@link ConfigGroup}——一个**可展开 / 收起的栏目**（可以再嵌栏目）；</li>
 *     <li>{@link ConfigOption}——一条**具体的配置项**（名称 + 右侧控件）。</li>
 * </ul>
 *
 * <p>界面只认这个接口：它按节点类型决定是画一行可点击的栏目标题，还是画一行
 * “名称 + 控件”。要加一个栏目 / 一个配置项，都只需要改
 * {@link StarwardConfigSchema}，界面代码不用动。</p>
 *
 * <p>之所以用“标记接口 + 两种实现”而不是枚举 / 泛型列表：栏目与配置项的行为差异很大
 * （前者可折叠、没有控件；后者有读写回调），分开建模比给一个万能类塞一堆字段清楚得多。</p>
 */
public interface ConfigNode
{
}
