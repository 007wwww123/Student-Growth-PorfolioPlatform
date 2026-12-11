package com.college.growth.importer.vo;

import java.util.List;
import lombok.Data;

/** 导入执行结果。 */
@Data
public class ImportResultVO {

    private Long taskId;

    private int totalRows;

    private int successRows;

    private int failedRows;

    /** SUCCESS / PARTIAL / FAILED */
    private String status;

    /** 本次涉及到的班级编码，逗号分隔；用于任务列表与回查「这批学生进了哪些班」。 */
    private String classCodes;

    /** 前 20 条失败明细。 */
    private List<ImportRowVO> errors;
}
