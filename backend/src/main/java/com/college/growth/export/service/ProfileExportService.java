package com.college.growth.export.service;

import com.college.growth.export.vo.ExportTaskVO;

/** 单人档案 Excel 导出。 */
public interface ProfileExportService {

    ExportTaskVO create(Long studentId, String academicYear);

    ExportTaskVO status(Long taskId);

    byte[] download(Long taskId);
}
