package com.college.growth.ai.service;

import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.List;
import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.LineSpacingRule;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBody;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTFonts;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTShd;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTabStop;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTabs;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblBorders;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcBorders;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTrPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STShd;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblWidth;
import org.springframework.stereotype.Component;

/**
 * 简历 Word（.docx）渲染。
 *
 * <p>版式对齐产品给定的简历样式：白底、细青金色带、深青段名色块、金线分隔、
 * 基本信息双列 + 证件照占位、经历按「时间 / 单位 / 角色」三列排布、条目用圆点。</p>
 *
 * <p>渲染只消费 {@link ResumeDocument}：页面预览与 Word 用同一份结构，避免两边字段或顺序
 * 不一致。页脚固定保留「AI 生成、投递前核对」的说明，文件脱离平台后仍能看出内容来源。</p>
 */
@Component
public class ResumeDocxRenderer {

    private static final String FONT = "微软雅黑";

    private static final String TEAL = "4E7281";

    private static final String GOLD = "C19F66";

    private static final String TEXT = "3F4A50";

    private static final String MUTED = "8A969C";

    private static final String BORDER = "D9DEE1";

    /** A4 纸宽 11906 twips，左右各 1.6cm，正文宽 10092 twips。 */
    private static final int CONTENT_WIDTH = 10092;

    private static final String NOTE = "本文件由 AI 依据学生成长档案生成，仅供草稿参考；对外投递前请核对事实，并补充照片与联系方式。";

    public byte[] render(ResumeDocument document) {
        if (document == null) {
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID, "简历内容为空，请重新生成");
        }
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configurePage(doc);
            renderBrand(doc, document);
            renderBasics(doc, document.basics());
            List<ResumeDocument.Section> sections = document.sections();
            for (int i = 0; i < sections.size(); i++) {
                if (i > 0) {
                    spacer(doc, 50);
                }
                renderSection(doc, sections.get(i));
            }
            renderFooter(doc);
            doc.getProperties().getCoreProperties().setTitle(ResumeDocument.TITLE);
            doc.write(out);
            return out.toByteArray();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(ResultCode.AI_UNAVAILABLE, "简历 Word 生成失败，请稍后重试");
        }
    }

    private void configurePage(XWPFDocument doc) {
        CTBody body = doc.getDocument().getBody();
        CTSectPr sectPr = body.isSetSectPr() ? body.getSectPr() : body.addNewSectPr();
        CTPageSz size = sectPr.isSetPgSz() ? sectPr.getPgSz() : sectPr.addNewPgSz();
        size.setW(BigInteger.valueOf(11906));
        size.setH(BigInteger.valueOf(16838));
        size.setOrient(STPageOrientation.PORTRAIT);

        CTPageMar margin = sectPr.isSetPgMar() ? sectPr.getPgMar() : sectPr.addNewPgMar();
        margin.setTop(BigInteger.valueOf(567));
        margin.setBottom(BigInteger.valueOf(567));
        margin.setLeft(BigInteger.valueOf(907));
        margin.setRight(BigInteger.valueOf(907));
        margin.setHeader(BigInteger.valueOf(425));
        margin.setFooter(BigInteger.valueOf(425));
        margin.setGutter(BigInteger.ZERO);
    }

    /** 页眉：左侧大标题，右侧标语与英文副标题，下方青金双色细带。 */
    private void renderBrand(XWPFDocument doc, ResumeDocument document) {
        XWPFTable header = table(doc, 1, 2, new int[]{3600, 6492});
        XWPFTableRow row = header.getRow(0);
        row.setHeight(800);

        XWPFTableCell titleCell = row.getCell(0);
        titleCell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        XWPFParagraph title = paragraph(titleCell);
        title.setSpacingAfter(0);
        title.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        run(title, document.title(), 28, true, TEAL, false);

        XWPFTableCell copyCell = row.getCell(1);
        copyCell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.BOTTOM);
        cellMargins(copyCell, 260, 240, 40, 80);
        leftBorder(copyCell, TEAL, 10);
        XWPFParagraph tagline = paragraph(copyCell);
        tagline.setSpacingAfter(20);
        run(tagline, document.tagline(), 8.5, false, MUTED, false);
        XWPFParagraph subtitle = copyCell.addParagraph();
        subtitle.setSpacingAfter(0);
        XWPFRun subtitleRun = run(subtitle, document.subtitle(), 16, false, TEAL, false);
        subtitleRun.setCharacterSpacing(40);

        tinyGap(doc);

        XWPFTable band = table(doc, 1, 2, new int[]{6660, 3432});
        XWPFTableRow bandRow = band.getRow(0);
        bandRow.setHeight(120);
        bandRow.getCell(0).setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        bandRow.getCell(1).setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        fill(bandRow.getCell(0), TEAL);
        fill(bandRow.getCell(1), GOLD);
        compact(bandRow.getCell(0));
        compact(bandRow.getCell(1));

        spacer(doc, 160);
    }

    /** 段名色块：深青底白字，右侧以金色细线延伸到页边。 */
    private void renderSection(XWPFDocument doc, ResumeDocument.Section section) {
        sectionHeading(doc, section.title());
        boolean hasContent = false;

        for (ResumeDocument.Block block : section.blocks()) {
            boolean hasHead = !block.period().isBlank()
                    || !block.organization().isBlank() || !block.role().isBlank();
            if (hasHead) {
                XWPFParagraph head = doc.createParagraph();
                head.setSpacingBefore(40);
                head.setSpacingAfter(10);
                head.setSpacingBetween(1.2, LineSpacingRule.AUTO);
                head.setIndentationLeft(120);
                tabStops(head, 2580, 6640);
                if (!block.period().isBlank()) {
                    run(head, block.period(), 10.5, false, TEAL, false);
                }
                if (!block.organization().isBlank()) {
                    head.createRun().addTab();
                    run(head, block.organization(), 10.5, false, TEXT, false);
                }
                if (!block.role().isBlank()) {
                    head.createRun().addTab();
                    run(head, block.role(), 10.5, false, TEXT, false);
                }
                hasContent = true;
            }
            for (ResumeDocument.Line line : block.lines()) {
                if (line.text() == null || line.text().isBlank()) {
                    continue;
                }
                XWPFParagraph paragraph = doc.createParagraph();
                paragraph.setSpacingBefore(0);
                paragraph.setSpacingAfter(0);
                paragraph.setSpacingBetween(1.3, LineSpacingRule.AUTO);
                if (line.bullet()) {
                    paragraph.setIndentationLeft(420);
                    paragraph.setIndentationHanging(300);
                    run(paragraph, "●  ", 7, false, TEAL, false);
                } else {
                    paragraph.setIndentationLeft(120);
                }
                run(paragraph, line.text(), 10.5, false, TEXT, false);
                hasContent = true;
            }
        }

        if (!hasContent) {
            XWPFParagraph pending = doc.createParagraph();
            pending.setSpacingBefore(40);
            pending.setSpacingAfter(40);
            pending.setIndentationLeft(120);
            run(pending, "（待补充）", 10, false, MUTED, true);
        }
    }

    private void sectionHeading(XWPFDocument doc, String title) {
        XWPFTable heading = table(doc, 1, 2, new int[]{3000, 7092});
        XWPFTableRow row = heading.getRow(0);
        row.setHeight(300);
        preventSplit(row);

        XWPFTableCell label = row.getCell(0);
        fill(label, TEAL);
        label.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        cellMargins(label, 20, 0, 20, 200);
        XWPFParagraph paragraph = paragraph(label);
        paragraph.setSpacingAfter(0);
        paragraph.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        paragraph.setKeepNext(true);
        run(paragraph, title, 12, true, "FFFFFF", false);

        XWPFTableCell line = row.getCell(1);
        line.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.BOTTOM);
        cellMargins(line, 0, 0, 30, 0);
        bottomBorder(line, GOLD, 12);
        compact(line);
    }

    /** 基本信息：左侧两列字段，右侧证件照占位框。 */
    private void renderBasics(XWPFDocument doc, List<ResumeDocument.BasicField> basics) {
        sectionHeading(doc, ResumeDocument.BASIC);
        tinyGap(doc);
        XWPFTable table = table(doc, 1, 2, new int[]{7292, 2800});
        XWPFTableRow row = table.getRow(0);
        row.setHeight(1800);
        preventSplit(row);

        XWPFTableCell fields = row.getCell(0);
        fields.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.TOP);
        cellMargins(fields, 60, 0, 40, 200);
        XWPFParagraph first = paragraph(fields);
        first.setSpacingAfter(0);
        first.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        if (basics.isEmpty()) {
            run(first, "（待补充）", 10, false, MUTED, true);
        }
        for (int i = 0; i < basics.size(); i += 2) {
            XWPFParagraph paragraph = i == 0 ? first : fields.addParagraph();
            paragraph.setSpacingAfter(30);
            paragraph.setSpacingBetween(1.3, LineSpacingRule.AUTO);
            tabStops(paragraph, 4200);
            basicField(paragraph, basics.get(i));
            if (i + 1 < basics.size()) {
                paragraph.createRun().addTab();
                basicField(paragraph, basics.get(i + 1));
            }
        }

        XWPFTableCell photo = row.getCell(1);
        photo.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        cellMargins(photo, 60, 100, 60, 100);
        allBorders(photo, BORDER, 8);
        XWPFParagraph placeholder = paragraph(photo);
        placeholder.setAlignment(ParagraphAlignment.CENTER);
        placeholder.setSpacingAfter(20);
        XWPFRun placeholderRun = run(placeholder, "照　片", 10, false, MUTED, false);
        placeholderRun.setCharacterSpacing(30);
        XWPFParagraph hint = photo.addParagraph();
        hint.setAlignment(ParagraphAlignment.CENTER);
        run(hint, "（可粘贴证件照）", 8, false, MUTED, false);

        spacer(doc, 60);
    }

    private void basicField(XWPFParagraph paragraph, ResumeDocument.BasicField field) {
        if (field.label() != null && !field.label().isBlank()) {
            run(paragraph, spacedLabel(field.label()), 10.5, false, TEXT, false);
            run(paragraph, "：", 10.5, false, TEXT, false);
        }
        run(paragraph, field.value(), 10.5, false, TEXT, false);
    }

    /** 两字字段补一个全角空格，与四字字段对齐，接近目标样式的「姓　名：」。 */
    private String spacedLabel(String label) {
        String value = label.replace(" ", "").replace("\u3000", "");
        if (value.length() == 2) {
            return value.charAt(0) + "\u3000" + value.charAt(1);
        }
        return value;
    }

    /** 页脚固定说明：放在页脚里，不占正文高度，也不会把一页简历挤成两页。 */
    private void renderFooter(XWPFDocument doc) {
        XWPFFooter footer = doc.createFooter(HeaderFooterType.DEFAULT);
        XWPFParagraph note = footer.createParagraph();
        note.setAlignment(ParagraphAlignment.CENTER);
        note.setSpacingBefore(0);
        note.setSpacingAfter(0);
        run(note, NOTE, 8, false, MUTED, true);
    }

    private void spacer(XWPFDocument doc, int twips) {
        XWPFParagraph spacer = doc.createParagraph();
        spacer.setSpacingBefore(0);
        spacer.setSpacingAfter(twips);
        spacer.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        run(spacer, " ", 2, false, "FFFFFF", false);
    }

    /**
     * 极小的分隔段落。相邻表格在 Word / LibreOffice 里可能被合并成一张表，
     * 合并后版式与边框都会走默认值；用一行 1pt 的空白把表格隔开。
     */
    private void tinyGap(XWPFDocument doc) {
        XWPFParagraph gap = doc.createParagraph();
        gap.setSpacingBefore(0);
        gap.setSpacingAfter(0);
        gap.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        run(gap, " ", 1, false, "FFFFFF", false);
    }

    private XWPFTable table(XWPFDocument doc, int rows, int cols, int[] widths) {
        XWPFTable table = doc.createTable(rows, cols);
        table.setWidth(String.valueOf(CONTENT_WIDTH));
        nilTableBorders(table);
        table.setCellMargins(0, 0, 0, 0);
        table.setTableAlignment(org.apache.poi.xwpf.usermodel.TableRowAlign.LEFT);
        CTTblGrid grid = table.getCTTbl().getTblGrid();
        if (grid == null) {
            grid = table.getCTTbl().addNewTblGrid();
        }
        if (grid.sizeOfGridColArray() == 0) {
            for (int width : widths) {
                grid.addNewGridCol().setW(BigInteger.valueOf(width));
            }
        }
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                if (col < widths.length) {
                    table.getRow(row).getCell(col).setWidth(String.valueOf(widths[col]));
                }
                paintCellBorders(table.getRow(row).getCell(col), "FFFFFF");
            }
        }
        return table;
    }

    /**
     * 用与底色相同的实线边框覆盖单元格默认边框。
     *
     * <p>部分渲染器会把 NIL 边框视为「未指定」并补上默认网格线；写成白色/同色实线后，
     * 视觉上等同无边框，同时照片框、金色分隔线等真实边框仍然可以覆盖。</p>
     */
    private void paintCellBorders(XWPFTableCell cell, String color) {
        CTTcBorders borders = tcBorders(cell);
        paint(borders.isSetTop() ? borders.getTop() : borders.addNewTop(), color);
        paint(borders.isSetLeft() ? borders.getLeft() : borders.addNewLeft(), color);
        paint(borders.isSetBottom() ? borders.getBottom() : borders.addNewBottom(), color);
        paint(borders.isSetRight() ? borders.getRight() : borders.addNewRight(), color);
    }

    private void paint(CTBorder border, String color) {
        border.setVal(STBorder.SINGLE);
        border.setColor(color);
        border.setSz(BigInteger.valueOf(8));
        border.setSpace(BigInteger.ZERO);
    }

    /**
     * 显式写入 NIL 表格边框。部分渲染器会把「没有 tblBorders」当成默认网格，
     * 这里写死无边框，单元格自己的边框（照片框、金线）仍然生效。
     */
    private void nilTableBorders(XWPFTable table) {
        CTTblPr properties = table.getCTTbl().getTblPr();
        if (properties == null) {
            properties = table.getCTTbl().addNewTblPr();
        }
        CTTblBorders borders = properties.isSetTblBorders()
                ? properties.getTblBorders() : properties.addNewTblBorders();
        nil(borders.isSetTop() ? borders.getTop() : borders.addNewTop());
        nil(borders.isSetLeft() ? borders.getLeft() : borders.addNewLeft());
        nil(borders.isSetBottom() ? borders.getBottom() : borders.addNewBottom());
        nil(borders.isSetRight() ? borders.getRight() : borders.addNewRight());
        nil(borders.isSetInsideH() ? borders.getInsideH() : borders.addNewInsideH());
        nil(borders.isSetInsideV() ? borders.getInsideV() : borders.addNewInsideV());
    }

    private void nil(CTBorder border) {
        border.setVal(STBorder.NIL);
        border.setSz(BigInteger.ZERO);
        border.setSpace(BigInteger.ZERO);
    }

    private XWPFParagraph paragraph(XWPFTableCell cell) {
        return cell.getParagraphs().get(0);
    }

    private void compact(XWPFTableCell cell) {
        cellMargins(cell, 0, 0, 0, 0);
        XWPFParagraph paragraph = paragraph(cell);
        paragraph.setSpacingBefore(0);
        paragraph.setSpacingAfter(0);
        paragraph.setSpacingBetween(1.0, LineSpacingRule.AUTO);
        run(paragraph, " ", 1, false, "FFFFFF", false);
    }

    private XWPFRun run(XWPFParagraph paragraph, String text, double size, boolean bold,
                        String color, boolean italic) {
        XWPFRun run = paragraph.createRun();
        run.setText(text == null ? "" : text);
        run.setFontSize(size);
        run.setBold(bold);
        run.setItalic(italic);
        run.setColor(color);
        run.setFontFamily(FONT);
        CTRPr rPr = run.getCTR().isSetRPr() ? run.getCTR().getRPr() : run.getCTR().addNewRPr();
        CTFonts fonts = rPr.sizeOfRFontsArray() > 0 ? rPr.getRFontsArray(0) : rPr.addNewRFonts();
        fonts.setEastAsia(FONT);
        return run;
    }

    private void tabStops(XWPFParagraph paragraph, int... positions) {
        CTPPr pPr = paragraph.getCTP().isSetPPr() ? paragraph.getCTP().getPPr() : paragraph.getCTP().addNewPPr();
        CTTabs tabs = pPr.isSetTabs() ? pPr.getTabs() : pPr.addNewTabs();
        for (int position : positions) {
            CTTabStop tab = tabs.addNewTab();
            tab.setVal(STTabJc.LEFT);
            tab.setPos(BigInteger.valueOf(position));
        }
    }

    private CTTcPr tcPr(XWPFTableCell cell) {
        return cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
    }

    private void fill(XWPFTableCell cell, String color) {
        CTTcPr properties = tcPr(cell);
        CTShd shading = properties.isSetShd() ? properties.getShd() : properties.addNewShd();
        shading.setVal(STShd.CLEAR);
        shading.setColor("auto");
        shading.setFill(color);
        paintCellBorders(cell, color);
    }

    private void cellMargins(XWPFTableCell cell, int top, int left, int bottom, int right) {
        CTTcPr properties = tcPr(cell);
        CTTcMar margins = properties.isSetTcMar() ? properties.getTcMar() : properties.addNewTcMar();
        setMargin(margins.isSetTop() ? margins.getTop() : margins.addNewTop(), top);
        setMargin(margins.isSetLeft() ? margins.getLeft() : margins.addNewLeft(), left);
        setMargin(margins.isSetBottom() ? margins.getBottom() : margins.addNewBottom(), bottom);
        setMargin(margins.isSetRight() ? margins.getRight() : margins.addNewRight(), right);
    }

    private void setMargin(CTTblWidth margin, int twips) {
        margin.setType(STTblWidth.DXA);
        margin.setW(BigInteger.valueOf(twips));
    }

    private void leftBorder(XWPFTableCell cell, String color, int size) {
        CTTcBorders borders = tcBorders(cell);
        CTBorder border = borders.isSetLeft() ? borders.getLeft() : borders.addNewLeft();
        border(border, color, size);
    }

    private void bottomBorder(XWPFTableCell cell, String color, int size) {
        CTTcBorders borders = tcBorders(cell);
        CTBorder border = borders.isSetBottom() ? borders.getBottom() : borders.addNewBottom();
        border(border, color, size);
    }

    private void allBorders(XWPFTableCell cell, String color, int size) {
        CTTcBorders borders = tcBorders(cell);
        border(borders.isSetTop() ? borders.getTop() : borders.addNewTop(), color, size);
        border(borders.isSetLeft() ? borders.getLeft() : borders.addNewLeft(), color, size);
        border(borders.isSetBottom() ? borders.getBottom() : borders.addNewBottom(), color, size);
        border(borders.isSetRight() ? borders.getRight() : borders.addNewRight(), color, size);
    }

    private CTTcBorders tcBorders(XWPFTableCell cell) {
        CTTcPr properties = tcPr(cell);
        return properties.isSetTcBorders() ? properties.getTcBorders() : properties.addNewTcBorders();
    }

    private void border(CTBorder border, String color, int size) {
        border.setVal(STBorder.SINGLE);
        border.setColor(color);
        border.setSz(BigInteger.valueOf(size));
        border.setSpace(BigInteger.ZERO);
    }

    private void preventSplit(XWPFTableRow row) {
        CTTrPr properties = row.getCtRow().isSetTrPr() ? row.getCtRow().getTrPr() : row.getCtRow().addNewTrPr();
        properties.addNewCantSplit();
    }
}
