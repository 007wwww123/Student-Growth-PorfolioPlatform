package com.college.growth.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.io.ByteArrayInputStream;
import java.util.stream.Collectors;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Word 简历渲染：docx 结构可打开、正文与说明完整，空内容明确报错。 */
class ResumeDocxRendererTest {

    @Test
    @DisplayName("纯文本简历渲染为可打开的 docx，保留段名与条目")
    void rendersDocx() throws Exception {
        byte[] bytes = new ResumeDocxRenderer().render("李明", """
                李明 · 软件工程专业本科生
                教育背景
                · 测试大学 软件工程 本科
                专业技能
                · Java / Spring Boot
                自我评价
                踏实，愿意从基础做起。
                """);

        assertTrue(bytes.length > 500);
        assertTrue(bytes[0] == 'P' && bytes[1] == 'K');
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            String text = document.getParagraphs().stream()
                    .map(XWPFParagraph::getText)
                    .collect(Collectors.joining("\n"));
            assertTrue(text.contains("李明"));
            assertTrue(text.contains("教育背景"));
            assertTrue(text.contains("测试大学 软件工程 本科"));
            assertTrue(text.contains("本文件由 AI"));
            assertTrue(document.getParagraphs().get(0).getRuns().get(0).isBold());
        }
    }

    @Test
    @DisplayName("空内容返回 EC-50201，不产出空白文档")
    void rejectsBlankContent() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> new ResumeDocxRenderer().render("李明", "  "));

        assertEquals(ResultCode.AI_RESPONSE_INVALID, error.getResultCode());
    }
}
