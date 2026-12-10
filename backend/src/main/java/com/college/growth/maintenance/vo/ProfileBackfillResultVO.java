package com.college.growth.maintenance.vo;

import java.util.List;
import lombok.Data;

/** 存量档案回填结果。 */
@Data
public class ProfileBackfillResultVO {

    /** 本次限定的板块；为空表示全部板块。 */
    private String sectionCode;

    /** 扫描的档案数（不含已归档的 LOCKED 档案）。 */
    private int scannedProfiles;

    /** 有字段被补齐的档案数。 */
    private int updatedProfiles;

    /** 无需补齐的档案数。 */
    private int unchangedProfiles;

    /** 写入的字段值总条数。 */
    private int writtenFields;

    /** 回填失败并被整体回滚的档案数。 */
    private int failedProfiles;

    /** 失败样本（最多 20 条，格式 "profileId：原因"），用于人工复核。 */
    private List<String> failures;

    /** 耗时毫秒。 */
    private long elapsedMs;
}
