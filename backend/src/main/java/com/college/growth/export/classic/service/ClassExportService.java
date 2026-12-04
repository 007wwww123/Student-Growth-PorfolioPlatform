package com.college.growth.export.classic.service;

import com.college.growth.export.classic.dto.ClassExportDTO;
import com.college.growth.export.vo.ExportTaskVO;

/** 班级汇总 Excel 导出。 */
public interface ClassExportService {

    ExportTaskVO create(ClassExportDTO dto);
}
