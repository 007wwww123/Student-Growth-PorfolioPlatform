package com.college.growth.ai.service;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.springframework.stereotype.Component;

/**
 * 简历 Word（.docx）渲染。
 *
 * <p>模型输出的是纯文本，这里按行做轻量排版：首行作居中标题，短行且无标点的作段名加粗，
 * 以「· / - / •」开头的作条目缩进。不解析 Markdown——提示词已要求模型不要输出 Markdown，
 * 按纯文本处理反而不会出现残缺的星号与井号。</p>
 *
 * <p>末尾固定加一行「AI 生成、投递前核对」的说明，文件脱离平台后仍能看出内容来源。</p>
 */
@Component
public class ResumeDocxRenderer {

    private static final int TITLE_SIZE = 16;

    private static final int HEADING_SIZE = 12;

    private static final int BODY_SIZE = 10;

    private static final String FONT = "微软雅黑";

    private static final String NOTE = "本文件由 AI 依据学生成长档案生成，仅供草稿参考；对外投递前请核对事实。";

    public byte[] render(String name, String content) {
        if (content == null || content.isBlank()) {
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID, "简历内容为空，请重新生成");
        }
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            List<String> lines = content.lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
            boolean first = true;
            for (String line : lines) {
                XWPFParagraph paragraph = document.createParagraph();
                if (first) {
                    paragraph.setAlignment(ParagraphAlignment.CENTER);
                    paragraph.setSpacingAfter(240);
                    run(paragraph, line, true, TITLE_SIZE);
                    first = false;
                    continue;
                }
                if (isBullet(line)) {
                    paragraph.setIndentationLeft(360);
                    paragraph.setSpacingAfter(40);
                    run(paragraph, "· " + stripBullet(line), false, BODY_SIZE);
                    continue;
                }
                if (isHeading(line)) {
                    paragraph.setSpacingBefore(180);
                    paragraph.setSpacingAfter(60);
                    run(paragraph, line, true, HEADING_SIZE);
                    continue;
                }
                paragraph.setSpacingAfter(60);
                run(paragraph, line, false, BODY_SIZE);
            }

            XWPFParagraph note = document.createParagraph();
            note.setSpacingBefore(360);
            XWPFRun noteRun = note.createRun();
            noteRun.setText(NOTE);
            noteRun.setItalic(true);
            noteRun.setColor("808080");
            noteRun.setFontSize(9);
            noteRun.setFontFamily(FONT);

            document.write(out);
            return out.toByteArray();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(ResultCode.AI_UNAVAILABLE, "简历 Word 生成失败，请稍后重试");
        }
    }

    private void run(XWPFParagraph paragraph, String text, boolean bold, int size) {
        XWPFRun run = paragraph.createRun();
        run.setText(text);
        run.setBold(bold);
        run.setFontSize(size);
        run.setFontFamily(FONT);
    }

    private boolean isBullet(String line) {
        return line.startsWith("·") || line.startsWith("•") || line.startsWith("- ")
                || line.startsWith("• ") || line.startsWith("· ");
    }

    private String stripBullet(String line) {
        String value = line.trim();
        while (value.startsWith("·") || value.startsWith("•") || value.startsWith("-")) {
            value = value.substring(1).trim();
        }
        return value;
    }

    /**
     * 段名判定：短行、不含冒号/句号。模型给出的「教育背景」「专业技能」等都落在这一档；
     * 长句与带冒号的「字段：值」仍按正文排版，避免整份简历都被加粗。
     */
    private boolean isHeading(String line) {
        return line.length() <= 24 && !line.contains("：") && !line.contains(":")
                && !line.contains("。") && !line.contains("；") && !line.contains(";");
    }
}
