package com.college.growth.export.service;

import com.college.growth.export.vo.ExportTaskVO;
import java.util.List;

/** 单人档案 Excel 导出。 */
public interface ProfileExportService {

    /**
     * 创建导出任务。
     *
     * @param sections 需要导出的板块编码（basic/academic/...），空表示全部六个
     */
    ExportTaskVO create(Long studentId, String academicYear, List<String> sections);

    ExportTaskVO status(Long taskId);

    byte[] download(Long taskId);
}
