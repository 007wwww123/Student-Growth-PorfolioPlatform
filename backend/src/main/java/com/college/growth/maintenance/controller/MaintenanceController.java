package com.college.growth.maintenance.controller;

import com.college.growth.common.result.Result;
import com.college.growth.maintenance.service.ProfileBackfillService;
import com.college.growth.maintenance.vo.ProfileBackfillResultVO;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运维补救接口。
 *
 * <p>这里的接口都不是日常业务动作，而是「上线后发现存量数据需要修一次」的显式入口；
 * 权限由服务层按系统管理位（{@code canManageSystem}）判定，不占用业务权限点，
 * 避免误把运维能力配给辅导员。</p>
 */
@RestController
@RequestMapping("/admin/maintenance")
public class MaintenanceController {

    private final ProfileBackfillService profileBackfillService;

    public MaintenanceController(ProfileBackfillService profileBackfillService) {
        this.profileBackfillService = profileBackfillService;
    }

    /**
     * 存量档案回填：为已存在但字段值空白的档案补齐 SIS 字段。
     *
     * <p>幂等，可重复执行；{@code section} 为空表示全部板块，{@code pageSize} 默认 200、上限 1000。</p>
     */
    @PostMapping("/profile-materialize/backfill")
    public Result<ProfileBackfillResultVO> backfillProfiles(
            @RequestParam(required = false) String section,
            @RequestParam(required = false) Integer pageSize) {
        return Result.success(profileBackfillService.backfill(section, pageSize));
    }
}
