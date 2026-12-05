package com.college.growth.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 简历解析：固定段名、经历三列、基本信息合并与信息保真。
 *
 * <p>解析是版式的入口，重点不是「排版好不好看」，而是模型输出的事实一条都不能丢。</p>
 */
class ResumeDocumentTest {

    private static final String SAMPLE = """
            基本信息
            姓　名：李明
            民　族：汉族
            电　话：13800000000
            教育背景
            2021.09-2025.06  某某科技大学  软件工程（本科）
            主修课程：
            数据结构、操作系统、计算机网络
            实习经历
            2024.07-2024.09  杭州某某科技有限公司  后端开发实习生
            · 负责订单模块接口开发
            · 参与数据库索引优化
            校园经历
            2023.03-2024.06  学生会  技术部部长
            · 组织校园编程比赛
            技能证书
            大学英语六级（CET-6）；
            普通话二级甲等；
            自我评价
            踏实，愿意从基础做起。
            """;

    @Test
    @DisplayName("按目标模板解析段落、三列经历与条目，并合并档案基本信息")
    void parsesTemplateSections() {
        ResumeFacts facts = new ResumeFacts(
                Map.of("姓名", "李明", "学号", "2024010101", "专业", "软件工程",
                        "班级", "软件2401", "入学年份", "2024", "学年", "2025-2026-1"),
                List.of());

        ResumeDocument document = ResumeDocument.parse(SAMPLE, facts);

        assertEquals("个人简历", document.title());
        assertEquals("Personal resume", document.subtitle());
        assertEquals(List.of("教育背景", "实习经历", "校园经历", "技能证书", "自我评价"),
                document.sections().stream().map(ResumeDocument.Section::title).toList());

        List<String> labels = document.basics().stream().map(ResumeDocument.BasicField::label).toList();
        assertEquals(List.of("姓名", "民族", "专业", "班级", "入学年份"), labels);
        assertFalse(document.basics().stream().anyMatch(field -> field.value().contains("13800000000")),
                "手机号即使模型写出来也不得进入简历");

        ResumeDocument.Block education = document.sections().get(0).blocks().get(0);
        assertEquals("2021.09-2025.06", education.period());
        assertEquals("某某科技大学", education.organization());
        assertEquals("软件工程（本科）", education.role());
        assertEquals(List.of("主修课程：", "数据结构、操作系统、计算机网络"),
                education.lines().stream().map(ResumeDocument.Line::text).toList());

        ResumeDocument.Block internship = document.sections().get(1).blocks().get(0);
        assertEquals("杭州某某科技有限公司", internship.organization());
        assertEquals("后端开发实习生", internship.role());
        assertTrue(internship.lines().stream().allMatch(ResumeDocument.Line::bullet));
        assertEquals(List.of("负责订单模块接口开发", "参与数据库索引优化"),
                internship.lines().stream().map(ResumeDocument.Line::text).toList());

        // 全文事实保真：每一段内容都能在结构里找到
        String flat = flatten(document);
        for (String expected : List.of("数据结构、操作系统、计算机网络", "负责订单模块接口开发",
                "参与数据库索引优化", "组织校园编程比赛", "普通话二级甲等；", "踏实，愿意从基础做起。")) {
            assertTrue(flat.contains(expected), "解析后丢失内容：" + expected);
        }
    }

    @Test
    @DisplayName("模型没有输出段名时整篇落到「简历正文」，不丢内容")
    void fallsBackToBody() {
        ResumeDocument document = ResumeDocument.parse("自由格式的一行\n另一行");

        assertEquals(1, document.sections().size());
        assertEquals("简历正文", document.sections().get(0).title());
        assertTrue(flatten(document).contains("自由格式的一行"));
        assertTrue(flatten(document).contains("另一行"));
    }

    @Test
    @DisplayName("认不出的短行不当作段名，作为正文保留")
    void keepsUnknownLine() {
        ResumeDocument document = ResumeDocument.parse("""
                教育背景
                2021.09-2025.06  某大学  本科
                其他补充
                一段没有段名的说明
                """);

        assertEquals(1, document.sections().size());
        String flat = flatten(document);
        assertTrue(flat.contains("其他补充"));
        assertTrue(flat.contains("一段没有段名的说明"));
    }

    @Test
    @DisplayName("空内容返回 EC-50201，不产出空白文档")
    void rejectsBlankContent() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> ResumeDocument.parse("  "));

        assertEquals(ResultCode.AI_RESPONSE_INVALID, error.getResultCode());
    }

    private String flatten(ResumeDocument document) {
        String basics = document.basics().stream()
                .map(field -> field.label() + "：" + field.value())
                .collect(Collectors.joining("\n"));
        String sections = document.sections().stream()
                .map(section -> section.title() + "\n" + section.blocks().stream()
                        .map(block -> block.period() + " " + block.organization() + " " + block.role() + "\n"
                                + block.lines().stream().map(ResumeDocument.Line::text)
                                .collect(Collectors.joining("\n")))
                        .collect(Collectors.joining("\n")))
                .collect(Collectors.joining("\n"));
        return basics + "\n" + sections;
    }
}
