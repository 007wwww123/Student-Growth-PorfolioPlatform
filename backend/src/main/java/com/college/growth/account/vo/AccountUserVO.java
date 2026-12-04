package com.college.growth.account.vo;

import java.time.LocalDateTime;
import lombok.Data;

/** 账号列表行。 */
@Data
public class AccountUserVO {

    private Long id;

    private String username;

    private String displayName;

    private String role;

    private String roleLabel;

    private Long studentId;

    private String studentNo;

    private String classCode;

    private String className;

    private Integer status;

    private LocalDateTime lastLoginAt;

    /** 是否持系统管理位：列表里要能一眼看出谁被授予。 */
    private boolean sysAdmin;

    /** 是否持最高权限：全系统唯一，可授予/收回/转交。 */
    private boolean superAdmin;

    /** 授予人展示名；为空表示历史升位或从未授予。 */
    private String grantedByName;

    /** 授予时间。 */
    private LocalDateTime grantedAt;
}
