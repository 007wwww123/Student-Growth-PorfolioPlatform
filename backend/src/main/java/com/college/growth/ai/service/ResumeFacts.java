package com.college.growth.ai.service;

import java.util.List;
import java.util.Map;

/**
 * 生成简历所需的脱敏事实集。
 *
 * <p>只保留「可以发给外部模型」的内容：数据采集阶段已经剔除敏感字段、
 * 生活心理板块与导师内部备注，这里再渲染成稳定的文本结构，提示词只依赖它。</p>
 *
 * @param header   简历抬头，如姓名 / 学号 / 专业 / 班级 / 学年
 * @param sections 分段事实，如「学业发展」「兴趣特长」「学业成果」
 */
public record ResumeFacts(Map<String, String> header, List<FactSection> sections) {

    /** 一个事实分段。 */
    public record FactSection(String title, List<String> lines) {
    }

    /** 四个内容板块都没有任何可用事实时为 true。 */
    public boolean isEmpty() {
        return sections == null || sections.stream()
                .allMatch(section -> section.lines() == null || section.lines().isEmpty());
    }

    /** 渲染成提示词里的资料正文；顺序由采集阶段决定。 */
    public String toPromptText() {
        StringBuilder text = new StringBuilder();
        if (header != null) {
            header.forEach((key, value) -> {
                if (value != null && !value.isBlank()) {
                    text.append("- ").append(key).append('：').append(value).append('\n');
                }
            });
        }
        if (sections != null) {
            for (FactSection section : sections) {
                if (section.lines() == null || section.lines().isEmpty()) {
                    continue;
                }
                text.append("\n【").append(section.title()).append("】\n");
                for (String line : section.lines()) {
                    text.append("- ").append(line).append('\n');
                }
            }
        }
        return text.toString().trim();
    }
}
