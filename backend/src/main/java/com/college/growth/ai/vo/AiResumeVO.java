package com.college.growth.ai.vo;

import java.util.List;
import lombok.Data;

/**
 * AI 生成的简历结果。
 *
 * <p>同时返回结构化字段与纯文本正文：结构化字段供页面预览与 Word 导出共用，
 * 纯文本正文继续保留，便于复制、排查以及旧客户端兼容。</p>
 */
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

    /** 纯文本正文，保留给复制与兼容场景。 */
    private String content;

    /** 抬头下的一句话定位；模型未输出时为空串。 */
    private String lead;

    /** 基本信息字段，按模板顺序成对展示。 */
    private List<BasicField> basics;

    /** 分段内容；不含基本信息。 */
    private List<Section> sections;

    /** 一个基本信息字段。 */
    @Data
    public static class BasicField {

        private String label;

        private String value;
    }

    /** 一个简历段落。 */
    @Data
    public static class Section {

        private String title;

        private List<Block> blocks;
    }

    /** 段内一段经历或说明。 */
    @Data
    public static class Block {

        private String period;

        private String organization;

        private String role;

        private List<Line> lines;
    }

    /** 一条明细；bullet 表示是否用圆点引出。 */
    @Data
    public static class Line {

        private String text;

        private boolean bullet;
    }
}
