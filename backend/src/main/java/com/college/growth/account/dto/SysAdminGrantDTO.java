package com.college.growth.account.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 授予 / 收回系统管理位入参。 */
@Data
public class SysAdminGrantDTO {

    /** true=授予，false=收回。必填，避免漏传时被当成「收回」静默生效。 */
    @NotNull(message = "enabled 不能为空")
    private Boolean enabled;
}
