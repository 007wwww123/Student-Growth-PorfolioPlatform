package com.college.growth.importer.vo;

import lombok.Data;

/**
 * 预览里按班级汇总的行数分布。
 *
 * <p>导入页要先回答一个问题：「这份文件里的学生，导入之后归谁看？」按班级分组后，
 * 越界班级（不是你带的班）会连同负责辅导员一起列出来，用户在执行前就能看到，
 * 而不是导入完成后才发现自己点不开这些学生。</p>
 */
@Data
public class ImportClassSummaryVO {

    private String classCode;

    private String className;

    /** 该班现任辅导员；班级不存在或未绑定时为 null。 */
    private String counselorName;

    private int rows;

    private int validRows;

    /** 是否在当前账号的导入范围内；false 表示这些行会被拦下。 */
    private boolean inScope;
}
