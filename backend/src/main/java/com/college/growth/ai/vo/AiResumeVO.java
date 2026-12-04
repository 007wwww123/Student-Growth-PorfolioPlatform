package com.college.growth.ai.vo;

import lombok.Data;

/** AI 生成的简历结果。 */
@Data
public class AiResumeVO {

    private Long studentId;

    private String academicYear;

    /** 实际调用的模型标识，便于排查「换了模型但内容没变」。 */
    private String model;

    /** 是否命中缓存（命中时不消耗配额）。 */
    private boolean cached;

    /** 生成时间，格式 `yyyy-MM-dd HH:mm`；命中缓存时是本次返回时间。 */
    private String generatedAt;

    /** 纯文本正文。 */
    private String content;
}
