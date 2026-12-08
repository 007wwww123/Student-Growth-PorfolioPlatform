package com.college.growth.account.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 转交最高权限入参。 */
@Data
public class SuperAdminTransferDTO {

    /** 接收方账号 ID；必须存在、启用，且不能是当前持有人自己。 */
    @NotNull(message = "targetUserId 不能为空")
    private Long targetUserId;
}
