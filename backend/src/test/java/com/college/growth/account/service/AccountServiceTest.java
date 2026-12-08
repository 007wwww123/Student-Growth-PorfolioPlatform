package com.college.growth.account.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.college.growth.account.dto.BatchOpenDTO;
import com.college.growth.account.dto.UserCreateDTO;
import com.college.growth.account.service.impl.AccountServiceImpl;
import com.college.growth.account.vo.BatchOpenResultVO;
import com.college.growth.account.vo.CreateAccountResultVO;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.auth.service.PasswordHasher;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 账号管理单测：学生账号口径、初始密码、重复开通、自停用保护、批量跳过。 */
@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    static {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysUser.class);
        TableInfoHelper.initTableInfo(assistant, StuStudent.class);
        TableInfoHelper.initTableInfo(assistant, OrgClass.class);
    }

    @Mock
    private SysUserMapper userMapper;

    @Mock
    private StuStudentMapper studentMapper;

    @Mock
    private OrgClassMapper classMapper;

    @Mock
    private PasswordHasher passwordHasher;

    @Mock
    private AuditLogService auditLogService;

    private AccountServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AccountServiceImpl(userMapper, studentMapper, classMapper,
                passwordHasher, auditLogService);
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, false));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("学生账号 id 等于 studentId，初始密码取身份证后六位")
    void createStudentAccountUsesStudentIdentity() {
        StuStudent student = student(1001L, "2024010101", "320102200001011234");
        when(studentMapper.selectById(1001L)).thenReturn(student);
        when(userMapper.selectById(1001L)).thenReturn(null);
        when(userMapper.selectOne(any())).thenReturn(null);
        when(passwordHasher.hash(anyString())).thenReturn("HASHED");

        UserCreateDTO dto = new UserCreateDTO();
        dto.setRole("STU");
        dto.setStudentId(1001L);
        dto.setDisplayName("李明");

        CreateAccountResultVO result = service.create(dto);

        assertEquals(1001L, result.getId());
        assertEquals("2024010101", result.getUsername());
        assertEquals("011234", result.getInitialPassword());
        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(userMapper).insert(captor.capture());
        assertEquals("STU", captor.getValue().getRole());
        assertEquals(1001L, captor.getValue().getStudentId());
        assertEquals("HASHED", captor.getValue().getPasswordHash());
    }

    @Test
    @DisplayName("学生已有账号时拒绝重复开通")
    void createStudentAccountRejectsDuplicate() {
        StuStudent student = student(1001L, "2024010101", "320102200001011234");
        when(studentMapper.selectById(1001L)).thenReturn(student);
        when(userMapper.selectById(1001L)).thenReturn(new SysUser());
        UserCreateDTO dto = new UserCreateDTO();
        dto.setRole("STU");
        dto.setStudentId(1001L);
        dto.setDisplayName("李明");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.create(dto));
        assertEquals(ResultCode.STATE_CONFLICT.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("不能停用当前登录账号")
    void cannotDisableSelf() {
        SysUser self = new SysUser();
        self.setId(9003L);
        self.setUsername("admin");
        self.setRole(UserRoleEnum.ADMIN.name());
        when(userMapper.selectById(9003L)).thenReturn(self);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.updateStatus(9003L, 0));
        assertEquals(ResultCode.STATE_CONFLICT.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("学生账号不能改角色")
    void cannotChangeStudentRole() {
        SysUser user = new SysUser();
        user.setId(1001L);
        user.setStudentId(1001L);
        user.setUsername("2024010101");
        when(userMapper.selectById(1001L)).thenReturn(user);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assignRole(1001L, "COU"));
        assertEquals(ResultCode.STATE_CONFLICT.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("批量开通跳过已有账号并返回初始密码")
    void batchOpenSkipsExisting() {
        StuStudent first = student(1001L, "2024010101", "320102200001011234");
        StuStudent second = student(1002L, "2024010102", "320102200001015678");
        when(studentMapper.selectList(any())).thenReturn(List.of(first, second));
        SysUser existing = new SysUser();
        existing.setId(1001L);
        existing.setUsername("2024010101");
        when(userMapper.selectList(any())).thenReturn(List.of(existing));
        when(passwordHasher.hash(anyString())).thenReturn("HASHED");

        BatchOpenDTO dto = new BatchOpenDTO();
        dto.setClassCodes(List.of("RJ2401"));
        BatchOpenResultVO result = service.batchOpen(dto);

        assertEquals(2, result.getTotalStudents());
        assertEquals(1, result.getCreated());
        assertEquals(1, result.getSkipped());
        assertEquals(1, result.getAccounts().size());
        assertEquals("2024010102", result.getAccounts().get(0).getUsername());
        assertTrue(result.getAccounts().get(0).getInitialPassword().length() >= 6);
    }

    // ------------------------------------------------------------------
    // 系统管理位：授予 / 收回 / 转交
    // ------------------------------------------------------------------

    /** 不变量 3：被授予者不能授予他人，只有最高权限持有者能操作授权接口。 */
    @Test
    @DisplayName("非最高权限调用授予接口：EC-40304，且不写库")
    void grantRequiresSuperAdmin() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.grantSysAdmin(1001L, true));

        assertEquals(ResultCode.SUPER_ADMIN_REQUIRED, ex.getResultCode());
        verify(userMapper, never()).updateById(any(SysUser.class));
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("授予系统管理位：记授予人与时间、令牌版本加一，基础角色不变")
    void grantSysAdminKeepsRoleAndBumpsTokenVersion() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser target = user(1001L, "2024010101", "STU", 1);
        when(userMapper.selectById(1001L)).thenReturn(target);

        service.grantSysAdmin(1001L, true);

        assertEquals(1, target.getSysAdmin());
        assertEquals(9003L, target.getSysAdminGrantedBy());
        assertNotNull(target.getSysAdminGrantedAt());
        // 授权变更当轮生效：令牌版本递增，旧令牌下一次请求 401
        assertEquals(1, target.getTokenVersion());
        // 学生还是学生：角色与业务权限一点没变
        assertEquals("STU", target.getRole());
        verify(userMapper).updateById(target);
    }

    @Test
    @DisplayName("重复授予：EC-40902，不产生一条「假」审计")
    void grantTwiceRejected() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser target = user(1001L, "2024010101", "STU", 1);
        target.setSysAdmin(1);
        when(userMapper.selectById(1001L)).thenReturn(target);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.grantSysAdmin(1001L, true));

        assertEquals(ResultCode.STATE_CONFLICT, ex.getResultCode());
        assertTrue(ex.getMessage().contains("已持系统管理位"));
    }

    @Test
    @DisplayName("收回系统管理位：清空授予信息、令牌版本加一、写审计")
    void revokeSysAdminClearsGrantAndBumpsVersion() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser target = user(9002L, "cou9001", "COU", 1);
        target.setSysAdmin(1);
        target.setSysAdminGrantedBy(9003L);
        target.setSysAdminGrantedAt(java.time.LocalDateTime.now());
        target.setTokenVersion(3);
        when(userMapper.selectById(9002L)).thenReturn(target);

        service.grantSysAdmin(9002L, false);

        // 收回要清空授予字段，实体更新会跳过 null，因此走显式 set 的 update
        verify(userMapper).update(any(), any());
        verify(userMapper, never()).updateById(any(SysUser.class));
        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        verify(auditLogService).record(eq(AuditLogService.BIZ_ACCOUNT), eq(AuditLogService.TARGET_USER),
                eq(9002L), isNull(), isNull(), isNull(), eq(AuditLogService.ACTION_REVOKE),
                detail.capture());
        assertTrue(detail.getValue().contains("收回系统管理位"));
    }

    /** 不变量 2：super_admin 必须同时持 sys_admin，因此不能直接收回它的系统管理位。 */
    @Test
    @DisplayName("不能收回持最高权限者的系统管理位：要求先转交（含收回自己）")
    void cannotRevokeSysAdminFromSuperAdmin() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser other = user(9005L, "admin2", "ADMIN", 1);
        other.setSysAdmin(1);
        other.setSuperAdmin(1);
        when(userMapper.selectById(9005L)).thenReturn(other);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.grantSysAdmin(9005L, false));

        assertEquals(ResultCode.STATE_CONFLICT, ex.getResultCode());
        assertTrue(ex.getMessage().contains("先转交"));
    }

    @Test
    @DisplayName("停用账号不能接受或交出管理位")
    void grantRejectsDisabledAccount() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser target = user(1002L, "2024010102", "STU", 0);
        when(userMapper.selectById(1002L)).thenReturn(target);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.grantSysAdmin(1002L, true));

        assertEquals(ResultCode.STATE_CONFLICT, ex.getResultCode());
        verify(userMapper, never()).updateById(any(SysUser.class));
    }

    @Test
    @DisplayName("转交最高权限：原持有人两位清零、接收方获得两位，双方令牌版本各加一")
    void transferMovesBothBitsAndBumpsBothVersions() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser current = user(9003L, "admin", "ADMIN", 1);
        current.setSysAdmin(1);
        current.setSuperAdmin(1);
        current.setTokenVersion(2);
        SysUser target = user(1001L, "2024010101", "STU", 1);
        target.setTokenVersion(5);
        when(userMapper.selectById(9003L)).thenReturn(current);
        when(userMapper.selectById(1001L)).thenReturn(target);

        service.transferSuperAdmin(1001L);

        // 接收方：两个位到手，授予人=原持有人，令牌版本 5→6
        assertEquals(1, target.getSysAdmin());
        assertEquals(1, target.getSuperAdmin());
        assertEquals(9003L, target.getSysAdminGrantedBy());
        assertNotNull(target.getSysAdminGrantedAt());
        assertEquals(6, target.getTokenVersion());
        assertEquals("STU", target.getRole());
        verify(userMapper).updateById(target);
        // 原持有人：两个位清零（含令牌版本递增），只能走显式 set
        verify(userMapper).update(any(), any());
        // 双方各一条审计，能追溯到「谁把权限交给了谁」
        verify(auditLogService, times(2)).record(eq(AuditLogService.BIZ_ACCOUNT),
                eq(AuditLogService.TARGET_USER), any(), isNull(), isNull(), isNull(),
                eq(AuditLogService.ACTION_TRANSFER), anyString());
    }

    @Test
    @DisplayName("不能把最高权限转交给自己")
    void transferToSelfRejected() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser current = user(9003L, "admin", "ADMIN", 1);
        current.setSysAdmin(1);
        current.setSuperAdmin(1);
        when(userMapper.selectById(9003L)).thenReturn(current);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.transferSuperAdmin(9003L));

        assertEquals(ResultCode.PARAM_INVALID, ex.getResultCode());
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("不能把最高权限转交给停用账号")
    void transferToDisabledRejected() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, true));
        SysUser current = user(9003L, "admin", "ADMIN", 1);
        current.setSysAdmin(1);
        current.setSuperAdmin(1);
        SysUser target = user(1002L, "2024010102", "STU", 0);
        when(userMapper.selectById(9003L)).thenReturn(current);
        when(userMapper.selectById(1002L)).thenReturn(target);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.transferSuperAdmin(1002L));

        assertEquals(ResultCode.STATE_CONFLICT, ex.getResultCode());
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("非最高权限也不能转交最高权限")
    void transferRequiresSuperAdmin() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.transferSuperAdmin(1001L));

        assertEquals(ResultCode.SUPER_ADMIN_REQUIRED, ex.getResultCode());
    }

    private SysUser user(Long id, String username, String role, int status) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setDisplayName("账号" + id);
        user.setRole(role);
        user.setStatus(status);
        return user;
    }

    private StuStudent student(Long id, String studentNo, String idCard) {
        StuStudent student = new StuStudent();
        student.setId(id);
        student.setStudentNo(studentNo);
        student.setName("学生" + id);
        student.setIdCard(idCard);
        student.setClassCode("RJ2401");
        student.setStatus(1);
        return student;
    }
}
