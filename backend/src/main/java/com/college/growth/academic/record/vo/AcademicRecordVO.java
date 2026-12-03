package com.college.growth.academic.record.vo;

import java.util.List;
import lombok.Data;

/** 学业成果聚合：成绩轨迹 + 证书 + 竞赛。 */
@Data
public class AcademicRecordVO {

    private Long studentId;

    private Integer enrollmentYear;

    public record CertificatePreset(String certType, String certName) {}

    private final List<CertificatePreset> certificatePresets = List.of(
            new CertificatePreset("外语", "大学英语四级（CET-4）"),
            new CertificatePreset("外语", "大学英语六级（CET-6）"),
            new CertificatePreset("计算机", "计算机二级"),
            new CertificatePreset("职业资格", "教师资格证"),
            new CertificatePreset("职业资格", "驾驶证"));

    private List<RankVO> ranks;

    private List<CertificateVO> certificates;

    private List<EventVO> events;

    /** 已认定通过的证书/竞赛数量（PENDING、REJECTED 不计）。 */
    private int passedCertificates;

    private int passedEvents;
}
