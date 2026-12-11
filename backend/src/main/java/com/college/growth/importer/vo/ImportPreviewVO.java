package com.college.growth.importer.vo;

import java.util.List;
import lombok.Data;

/** 导入预览：表头、行数、范围说明、按班级分布与前 20 行校验结果。 */
@Data
public class ImportPreviewVO {

    private String fileName;

    private List<String> headers;

    private List<String> expectedHeaders;

    private boolean headerValid;

    private int totalRows;

    private int validRows;

    private int invalidRows;

    /** 是否可导入全部启用班级（只有管理员角色为 true）；系统管理位不扩大导入范围。 */
    private boolean allClasses;

    /** 范围说明，如「本班：RJ2401」「全部启用班级」；前端原样展示。 */
    private String scopeDescription;

    /** 文件里出现的班级及行数；越界班级 inScope=false。 */
    private List<ImportClassSummaryVO> classSummary;

    /** 前 20 行（含错误原因），供预览页样本展示。 */
    private List<ImportRowVO> rows;

    /** 全部非法行（上限 200）：不能只给前 20 行，否则越界错误会被样本截断掉。 */
    private List<ImportRowVO> errors;

    /** 非法行超过上限时为 true，前端提示「请下载回执查看全部」。 */
    private boolean errorsTruncated;
}
