/**
 * 原版统计（Statistics）的本模组扩展包。
 *
 * <ul>
 *     <li>{@code ModStats}：custom 统计键的延迟注册与 {@code awardStat} 计数入口；</li>
 *     <li>{@code PlayerStatsEvents}：订阅已有的模组事件（星核激活 / 引路星传送 / 风味变化）计数；</li>
 *     <li>其余玩家动作在各自成功分支里直接调 {@code ModStats#award}。</li>
 * </ul>
 *
 * <p>这里只做“计数”与注册；展示交给原版统计界面，落盘交给原版 {@code ServerStatsCounter}。
 * 只统计玩家亲身参与的动作，自然事件（流星雨 / 流星落地 / 落星簇形成）不归属任何玩家，
 * 不计入。</p>
 */
package com.glasstarnight.starwardhearth.stat;
