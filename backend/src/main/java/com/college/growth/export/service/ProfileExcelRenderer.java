package com.college.growth.export.service;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * 单人档案 Excel 渲染。
 *
 * <p>输出一个工作簿：「档案概览」放学生信息、六板块状态和保密说明，
 * 每个板块一张工作表（字段 / 内容），另有「已认定成果」列出审核通过的证书与竞赛科研。
 * 打印页脚保留「仅供内部使用 + 学生 + 导出人」的追溯信息。</p>
 */
@Component
public class ProfileExcelRenderer {

    private static final String CONFIDENTIAL = "仅供内部使用";

    /** 内容列宽约 80 字符，按中文 45 字一行估算行高，避免长文本被截断。 */
    private static final int VALUE_COLUMN_WIDTH = 80 * 256;

    private static final int VALUE_CHARS_PER_LINE = 45;

    public byte[] render(ProfileExportData data) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            overview(workbook, styles, data);
            for (ProfileExportData.Section section : data.getSections()) {
                sectionSheet(workbook, styles, data, section);
            }
            achievements(workbook, styles, data);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.EXPORT_GENERATE_FAILED,
                    "档案生成失败：" + ex.getMessage());
        }
    }

    private void overview(XSSFWorkbook workbook, Styles styles, ProfileExportData data) {
        Sheet sheet = workbook.createSheet("档案概览");
        sheet.setColumnWidth(0, 20 * 256);
        sheet.setColumnWidth(1, 36 * 256);
        sheet.setColumnWidth(2, 14 * 256);
        decorate(sheet, data);

        Row title = sheet.createRow(0);
        text(title, 0, "学生成长档案", styles.title);

        int rowIndex = 2;
        rowIndex = infoRow(sheet, styles, rowIndex, "姓名", data.getStudentName());
        rowIndex = infoRow(sheet, styles, rowIndex, "学号", data.getStudentNo());
        rowIndex = infoRow(sheet, styles, rowIndex, "班级", data.getClassName());
        rowIndex = infoRow(sheet, styles, rowIndex, "专业", data.getMajorName());
        rowIndex = infoRow(sheet, styles, rowIndex, "学年", data.getAcademicYear());
        rowIndex = infoRow(sheet, styles, rowIndex, "导出人", data.getExporterName());
        rowIndex = infoRow(sheet, styles, rowIndex, "导出时间", data.getExportedAt());

        rowIndex++;
        Row header = sheet.createRow(rowIndex++);
        text(header, 0, "板块", styles.header);
        text(header, 1, "审核状态", styles.header);
        text(header, 2, "完成度", styles.header);
        for (ProfileExportData.Section section : data.getSections()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, section.getName(), styles.label);
            text(row, 1, section.getStatus(), styles.wrap);
            text(row, 2, section.getCompleteness() + "%", styles.wrap);
        }

        rowIndex++;
        Row note = sheet.createRow(rowIndex);
        text(note, 0, "本文件仅供内部使用；导出人：" + nullSafe(data.getExporterName())
                + "；导出时间：" + nullSafe(data.getExportedAt()), styles.note);
    }

    private void sectionSheet(XSSFWorkbook workbook, Styles styles, ProfileExportData data,
                              ProfileExportData.Section section) {
        Sheet sheet = workbook.createSheet(section.getName());
        sheet.setColumnWidth(0, 24 * 256);
        sheet.setColumnWidth(1, VALUE_COLUMN_WIDTH);
        decorate(sheet, data);

        Row title = sheet.createRow(0);
        text(title, 0, section.getName() + "（" + section.getStatus()
                + "，完成度 " + section.getCompleteness() + "%）", styles.title);

        Row header = sheet.createRow(2);
        text(header, 0, "字段", styles.header);
        text(header, 1, "内容", styles.header);

        int rowIndex = 3;
        if (section.getLines() == null || section.getLines().isEmpty()) {
            text(sheet.createRow(rowIndex), 0, "（暂无内容）", styles.wrap);
            return;
        }
        for (ProfileExportData.Line line : section.getLines()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, line.getLabel(), styles.label);
            text(row, 1, nullSafe(line.getValue()), styles.wrap);
            row.setHeightInPoints(heightOf(line.getValue()));
        }
    }

    private void achievements(XSSFWorkbook workbook, Styles styles, ProfileExportData data) {
        boolean noCertificates = data.getCertificates() == null || data.getCertificates().isEmpty();
        boolean noEvents = data.getEvents() == null || data.getEvents().isEmpty();
        if (noCertificates && noEvents) {
            return;
        }
        Sheet sheet = workbook.createSheet("已认定成果");
        sheet.setColumnWidth(0, 18 * 256);
        sheet.setColumnWidth(1, VALUE_COLUMN_WIDTH);
        decorate(sheet, data);

        Row title = sheet.createRow(0);
        text(title, 0, "已认定成果（仅列出审核通过的记录）", styles.title);

        Row header = sheet.createRow(2);
        text(header, 0, "类型", styles.header);
        text(header, 1, "名称", styles.header);

        int rowIndex = 3;
        for (String certificate : data.getCertificates() == null ? List.<String>of()
                : data.getCertificates()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, "证书", styles.label);
            text(row, 1, nullSafe(certificate), styles.wrap);
        }
        for (String event : data.getEvents() == null ? List.<String>of() : data.getEvents()) {
            Row row = sheet.createRow(rowIndex++);
            text(row, 0, "竞赛/科研", styles.label);
            text(row, 1, nullSafe(event), styles.wrap);
        }
    }

    /**
     * 打印页脚：名字、学号、导出人和日期都放进去，Excel 转载后仍能追溯来源。
     */
    private void decorate(Sheet sheet, ProfileExportData data) {
        sheet.getFooter().setLeft("导出人：" + nullSafe(data.getExporterName()));
        sheet.getFooter().setCenter(CONFIDENTIAL);
        sheet.getFooter().setRight(nullSafe(data.getStudentName()) + " · "
                + nullSafe(data.getStudentNo()) + " · " + nullSafe(data.getExportedAt()));
    }

    private int infoRow(Sheet sheet, Styles styles, int rowIndex, String label, String value) {
        Row row = sheet.createRow(rowIndex);
        text(row, 0, label, styles.label);
        text(row, 1, nullSafe(value), styles.wrap);
        return rowIndex + 1;
    }

    private void text(Row row, int column, String value, CellStyle style) {
        if (row.getCell(column) == null) {
            row.createCell(column);
        }
        row.getCell(column).setCellValue(value == null ? "" : value);
        if (style != null) {
            row.getCell(column).setCellStyle(style);
        }
    }

    private float heightOf(String value) {
        if (value == null || value.isEmpty()) {
            return 15F;
        }
        int lines = 1;
        int current = 0;
        for (char ch : value.toCharArray()) {
            if (ch == '\n') {
                lines++;
                current = 0;
            } else {
                current++;
                if (current >= VALUE_CHARS_PER_LINE) {
                    lines++;
                    current = 0;
                }
            }
        }
        return Math.min(150F, lines * 15F);
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    /** 一簿内的样式集合：POI 的 CellStyle 必须由 workbook 创建且不能跨簿复用。 */
    private static final class Styles {

        private final CellStyle title;

        private final CellStyle label;

        private final CellStyle header;

        private final CellStyle wrap;

        private final CellStyle note;

        private Styles(Workbook workbook) {
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            title = workbook.createCellStyle();
            title.setFont(titleFont);

            Font bold = workbook.createFont();
            bold.setBold(true);
            label = workbook.createCellStyle();
            label.setFont(bold);
            label.setWrapText(true);
            label.setVerticalAlignment(VerticalAlignment.TOP);

            header = workbook.createCellStyle();
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setBorderBottom(BorderStyle.THIN);
            header.setVerticalAlignment(VerticalAlignment.CENTER);

            wrap = workbook.createCellStyle();
            wrap.setWrapText(true);
            wrap.setVerticalAlignment(VerticalAlignment.TOP);

            note = workbook.createCellStyle();
            Font noteFont = workbook.createFont();
            noteFont.setItalic(true);
            noteFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            note.setFont(noteFont);
        }
    }
}
