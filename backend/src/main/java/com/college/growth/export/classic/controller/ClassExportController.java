package com.college.growth.export.classic.controller;

import com.college.growth.common.result.Result;
import com.college.growth.export.classic.dto.ClassExportDTO;
import com.college.growth.export.classic.service.ClassExportService;
import com.college.growth.export.vo.ExportTaskVO;
import com.college.growth.permission.support.RequirePermission;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 班级汇总 Excel 导出接口。
 *
 * <p>仅辅导员导出本班；包含手机号/身份证号时由页面二次确认，服务端不再要求管理员审批。
 * 每次导出都会写审计，记录所选列与是否包含敏感列。</p>
 */
@RestController
@RequestMapping("/export/class")
public class ClassExportController {

    private final ClassExportService classExportService;

    public ClassExportController(ClassExportService classExportService) {
        this.classExportService = classExportService;
    }

    @PostMapping
    @RequirePermission("export:class:excel")
    public Result<ExportTaskVO> create(@Valid @RequestBody ClassExportDTO dto) {
        return Result.success(classExportService.create(dto));
    }
}
