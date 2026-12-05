package com.college.growth.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Word 简历渲染：版式关键元素、内容完整性与空内容报错。 */
class ResumeDocxRendererTest {

    private static final String SAMPLE = """
            基本信息
            姓　名：李明
            民　族：汉族
            教育背景
            2021.09-2025.06  某某科技大学  软件工程（本科）
            主修课程：
            数据结构、操作系统
            实习经历
            2024.07-2024.09  杭州某某科技有限公司  后端开发实习生
            · 负责订单模块接口开发
            · 参与数据库索引优化
            校园经历
            2023.03-2024.06  学生会  技术部部长
            · 组织校园编程比赛
            技能证书
            大学英语六级（CET-6）；
            自我评价
            踏实，愿意从基础做起。
            """;

    @Test
    @DisplayName("渲染为目标模板：青金配色、段名色块、双列信息、三列经历与圆点条目")
    void rendersTargetTemplate() throws Exception {
        ResumeFacts facts = new ResumeFacts(
                Map.of("姓名", "李明", "专业", "软件工程", "班级", "软件2401",
                        "入学年份", "2024", "学号", "2024010101"),
                List.of());
        byte[] bytes = new ResumeDocxRenderer().render(ResumeDocument.parse(SAMPLE, facts));

        assertTrue(bytes.length > 2000);
        assertTrue(bytes[0] == 'P' && bytes[1] == 'K');
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            String text = allText(document);
            for (String expected : List.of("个人简历", "Personal resume", "细心从每一个小细节开始。",
                    "基本信息", "教育背景", "实习经历", "校园经历", "技能证书", "自我评价",
                    "李明", "汉族", "软件工程", "软件2401", "2021.09-2025.06",
                    "某某科技大学", "软件工程（本科）", "负责订单模块接口开发",
                    "组织校园编程比赛", "大学英语六级（CET-6）；", "踏实，愿意从基础做起。")) {
                assertTrue(text.contains(expected), "Word 中缺少内容：" + expected);
            }
            assertTrue(text.contains("●"), "条目应使用圆点");
            assertTrue(text.contains("本文件由 AI"));
            assertTrue(text.contains("照　片"), "应保留证件照占位");

            // 抬头标题：第一张表的第一格，为加粗标题
            XWPFTable header = document.getTables().get(0);
            assertTrue(header.getRow(0).getCell(0).getParagraphs().get(0).getRuns().get(0).isBold());
            assertEquals("个人简历", header.getRow(0).getCell(0).getText());

            // A4 纵向
            assertEquals("11906",
                    document.getDocument().getBody().getSectPr().getPgSz().getW().toString());
            assertEquals("16838",
                    document.getDocument().getBody().getSectPr().getPgSz().getH().toString());

            String xml = document.getDocument().xmlText();
            assertTrue(xml.contains("4E7281"), "缺少主色深青");
            assertTrue(xml.contains("C19F66"), "缺少金色分隔线");
            assertFalse(xml.contains("13800000000"));
        }
    }

    @Test
    @DisplayName("空内容返回 EC-50201，不产出空白文档")
    void rejectsBlankContent() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> new ResumeDocxRenderer().render((ResumeDocument) null));

        assertEquals(ResultCode.AI_RESPONSE_INVALID, error.getResultCode());
    }

    private String allText(XWPFDocument document) {
        StringBuilder text = new StringBuilder();
        document.getParagraphs().stream().map(XWPFParagraph::getText)
                .forEach(line -> text.append(line).append('\n'));
        for (XWPFTable table : document.getTables()) {
            for (var row : table.getRows()) {
                for (var cell : row.getTableCells()) {
                    text.append(cell.getText()).append('\n');
                }
            }
        }
        document.getFooterList().forEach(footer -> footer.getParagraphs().stream()
                .map(XWPFParagraph::getText)
                .forEach(line -> text.append(line).append('\n')));
        return text.toString();
    }
}
