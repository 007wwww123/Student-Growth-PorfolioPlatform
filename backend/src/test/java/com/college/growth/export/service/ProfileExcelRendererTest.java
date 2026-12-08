package com.college.growth.export.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Excel 渲染冒烟：概览、板块明细、成果与保密页脚。 */
class ProfileExcelRendererTest {

    @Test
    @DisplayName("render chinese profile workbook")
    void renderChineseProfile() throws Exception {
        ProfileExportData data = sampleData();

        byte[] bytes = new ProfileExcelRenderer().render(data);

        assertTrue(bytes.length > 1000);
        assertTrue(bytes[0] == 'P' && bytes[1] == 'K');
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(3, workbook.getNumberOfSheets());

            Sheet overview = workbook.getSheet("档案概览");
            assertNotNull(overview);
            assertEquals("姓名", overview.getRow(2).getCell(0).getStringCellValue());
            assertEquals("李明", overview.getRow(2).getCell(1).getStringCellValue());
            assertEquals("2024010101", overview.getRow(3).getCell(1).getStringCellValue());
            assertTrue(overview.getFooter().getCenter().contains("仅供内部使用"));

            Sheet section = workbook.getSheet("基本信息");
            assertNotNull(section);
            assertEquals("姓名", section.getRow(3).getCell(0).getStringCellValue());
            assertEquals("李明", section.getRow(3).getCell(1).getStringCellValue());

            Sheet achievements = workbook.getSheet("已认定成果");
            assertNotNull(achievements);
            assertEquals("证书", achievements.getRow(3).getCell(0).getStringCellValue());
            assertEquals("大学英语四级（CET-4）", achievements.getRow(3).getCell(1).getStringCellValue());
            assertEquals("竞赛/科研", achievements.getRow(4).getCell(0).getStringCellValue());
        }
    }

    @Test
    @DisplayName("skip achievements sheet when nothing passed and keep empty section marker")
    void emptySectionsAndAchievements() throws Exception {
        ProfileExportData data = sampleData();
        ProfileExportData.Section empty = new ProfileExportData.Section();
        empty.setName("兴趣特长");
        empty.setStatus("草稿");
        empty.setCompleteness("0");
        empty.setLines(List.of());
        data.setSections(List.of(empty));
        data.setCertificates(List.of());
        data.setEvents(List.of());

        byte[] bytes = new ProfileExcelRenderer().render(data);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(2, workbook.getNumberOfSheets());
            assertNull(workbook.getSheet("已认定成果"));
            Sheet section = workbook.getSheet("兴趣特长");
            assertEquals("（暂无内容）", section.getRow(3).getCell(0).getStringCellValue());
        }
    }

    @Test
    @DisplayName("only selected modules get their own sheets")
    void rendersOnlySelectedModules() throws Exception {
        ProfileExportData data = sampleData();
        data.setCertificates(List.of());
        data.setEvents(List.of());
        ProfileExportData.Section academic = new ProfileExportData.Section();
        academic.setName("学业发展");
        academic.setStatus("已通过");
        academic.setCompleteness("100");
        academic.setLines(List.of(new ProfileExportData.Line("短期学业目标", "考研")));
        data.setSections(List.of(data.getSections().get(0), academic));

        byte[] bytes = new ProfileExcelRenderer().render(data);

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertEquals(3, workbook.getNumberOfSheets());
            assertNotNull(workbook.getSheet("档案概览"));
            assertNotNull(workbook.getSheet("基本信息"));
            assertNotNull(workbook.getSheet("学业发展"));
            assertNull(workbook.getSheet("兴趣特长"));
            assertNull(workbook.getSheet("已认定成果"));
        }
    }

    private ProfileExportData sampleData() {
        ProfileExportData data = new ProfileExportData();
        data.setStudentName("李明");
        data.setStudentNo("2024010101");
        data.setClassName("软件2401");
        data.setMajorName("软件工程");
        data.setAcademicYear("2025-2026-1");
        data.setExporterName("辅导员甲");
        data.setExportedAt("2026-11-28 18:00:00");

        ProfileExportData.Section section = new ProfileExportData.Section();
        section.setName("基本信息");
        section.setStatus("已通过");
        section.setCompleteness("100");
        section.setLines(List.of(new ProfileExportData.Line("姓名", "李明")));
        data.setSections(List.of(section));
        data.setCertificates(List.of("大学英语四级（CET-4）"));
        data.setEvents(List.of("数学建模竞赛（NATIONAL）"));
        return data;
    }
}
