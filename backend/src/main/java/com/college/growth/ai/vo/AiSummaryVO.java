package com.college.growth.ai.vo;

import lombok.Data;

/** AI 生成的学院 / 班级现状总结。 */
@Data
public class AiSummaryVO {

    private String academicYear;

    /** 数据范围文案，与看板一致：全院 / 我的班级 / 指定班级名。 */
    private String scopeLabel;

    private String model;

    private boolean cached;

    private String generatedAt;

    /** 纯文本正文。 */
    private String content;
}
