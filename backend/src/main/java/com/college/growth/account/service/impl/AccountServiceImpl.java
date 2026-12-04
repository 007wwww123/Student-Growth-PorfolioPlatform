package com.college.growth.account.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.college.growth.account.dto.BatchOpenDTO;
import com.college.growth.account.dto.UserCreateDTO;
import com.college.growth.account.service.AccountService;
import com.college.growth.account.vo.AccountUserVO;
import com.college.growth.account.vo.BatchOpenItemVO;
import com.college.growth.account.vo.BatchOpenResultVO;
import com.college.growth.account.vo.CreateAccountResultVO;
import com.college.growth.account.vo.ResetPasswordResultVO;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.auth.service.PasswordHasher;
import com.college.growth.auth.service.PasswordPolicy;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.result.PageResult;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.security.IdCardCrypto;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.TextUtils;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号管理实现。
 *
 * <p>账号口径沿用登录体系：学生账号 {@code id = student_id}、登录名 = 学号；
 * 辅导员/管理员使用雪花 ID 与自填登录名。初始密码默认「身份证后六位」，
 * 没有身份证时退化为学号后六位；管理员也可显式传入密码。</p>
 *
 * <p>安全边界：初始密码只在创建/重置响应中返回一次，审计与日志只记动作不记密码；
 * 不允许停用自己、不允许把学生账号改成其他角色。</p>
 */
@Service
public class AccountServiceImpl implements AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountServiceImpl.class);

    private static final int ENABLED = 1;

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final char[] UPPERS = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private static final char[] LOWERS = "abcdefghijkmnpqrstuvwxyz".toCharArray();

    private static final char[] DIGITS = "23456789".toCharArray();

    private static final char[] SYMBOLS = "!@#$%^&*".toCharArray();

    private final SysUserMapper userMapper;

    private final StuStudentMapper studentMapper;

    private final OrgClassMapper classMapper;

    private final PasswordHasher passwordHasher;

    private final AuditLogService auditLogService;

    public AccountServiceImpl(SysUserMapper userMapper, StuStudentMapper studentMapper,
                              OrgClassMapper classMapper, PasswordHasher passwordHasher,
                              AuditLogService auditLogService) {
        this.userMapper = userMapper;
        this.studentMapper = studentMapper;
        this.classMapper = classMapper;
        this.passwordHasher = passwordHasher;
        this.auditLogService = auditLogService;
    }

    @Override
    public PageResult<AccountUserVO> list(String role, Integer status, String keyword,
                                          long pageNum, long pageSize) {
        requireAdmin();
        long num = Math.max(1, pageNum);
        long size = Math.min(Math.max(1, pageSize), 100);
        UserRoleEnum roleEnum = TextUtils.isBlank(role) ? null : parseRole(role);
        String kw = TextUtils.isBlank(keyword) ? null : keyword.trim();
        IPage<SysUser> page = userMapper.selectPage(new Page<>(num, size),
                Wrappers.<SysUser>lambdaQuery()
                        .eq(roleEnum != null, SysUser::getRole, roleEnum == null ? null : roleEnum.name())
                        .eq(status != null, SysUser::getStatus, status)
                        .and(kw != null, wrapper -> wrapper.like(SysUser::getUsername, kw)
                                .or().like(SysUser::getDisplayName, kw))
                        .orderByAsc(SysUser::getId));
        List<SysUser> records = page.getRecords();
        Map<Long, StuStudent> students = loadStudents(records);
        Map<String, String> classNames = classNames(students.values());
        Map<Long, String> granterNames = granterNames(records);
        List<AccountUserVO> rows = new ArrayList<>(records.size());
        for (SysUser user : records) {
            StuStudent student = user.getStudentId() == null ? null : students.get(user.getStudentId());
            rows.add(toVO(user, student, classNames, granterNames));
        }
        return new PageResult<>(rows, page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateAccountResultVO create(UserCreateDTO dto) {
        requireAdmin();
        UserRoleEnum role = parseRole(dto.getRole());
        SysUser user = new SysUser();
        String initialPassword;
        if (role == UserRoleEnum.STU) {
            StuStudent student = requireStudent(dto.getStudentId());
            if (userMapper.selectById(student.getId()) != null) {
                throw new BusinessException(ResultCode.STATE_CONFLICT,
                        "该学生已有账号：" + student.getStudentNo());
            }
            user.setId(student.getId());
            user.setUsername(student.getStudentNo());
            user.setDisplayName(student.getName());
            user.setStudentId(student.getId());
            initialPassword = TextUtils.isBlank(dto.getPassword())
                    ? initialPasswordOf(student) : requireStrongPassword(dto.getPassword());
        } else {
            String username = TextUtils.isBlank(dto.getUsername()) ? null : dto.getUsername().trim();
            if (username == null) {
                throw new BusinessException(ResultCode.PARAM_MISSING, "登录名不能为空");
            }
            user.setId(IdWorker.getId());
            user.setUsername(username);
            user.setDisplayName(dto.getDisplayName().trim());
            initialPassword = TextUtils.isBlank(dto.getPassword())
                    ? randomPassword() : requireStrongPassword(dto.getPassword());
        }
        if (findByUsername(user.getUsername(), null) != null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "登录名已存在：" + user.getUsername());
        }
        user.setRole(role.name());
        user.setPasswordHash(passwordHasher.hash(initialPassword));
        user.setStatus(ENABLED);
        user.setTempGrant(0);
        // 初始密码只交付一次，首次登录必须改密
        user.setMustChangePassword(1);
        if (role == UserRoleEnum.ADMIN) {
            // 改造前「角色是 ADMIN」就等于「管理员」，建号时同步打开管理位并记下授予人，
            // 否则会建出一个「角色是管理员却什么都点不了」的空账号。管理位之后仍可单独收回，
            // 最高权限不在此处授予（只能转交）。
            user.setSysAdmin(1);
            user.setSysAdminGrantedBy(UserContext.get().userId());
            user.setSysAdminGrantedAt(LocalDateTime.now());
        }
        userMapper.insert(user);
        audit(AuditLogService.ACTION_CREATE, user.getId(), "开通账号：" + user.getUsername()
                + "（" + role.getLabel() + "）");

        CreateAccountResultVO result = new CreateAccountResultVO();
        result.setId(user.getId());
        result.setUsername(user.getUsername());
        result.setDisplayName(user.getDisplayName());
        result.setRole(user.getRole());
        result.setRoleLabel(role.getLabel());
        result.setInitialPassword(initialPassword);
        log.info("开通账号 id={} role={} operator={}", user.getId(), role, UserContext.get().userId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ResetPasswordResultVO resetPassword(Long userId, String newPassword) {
        requireAdmin();
        SysUser user = requireUser(userId);
        String password = TextUtils.isBlank(newPassword) ? randomPassword()
                : requireStrongPassword(newPassword);
        user.setPasswordHash(passwordHasher.hash(password));
        // 管理员重置后用户必须改密；同时递增令牌版本，让旧会话立即失效
        user.setMustChangePassword(1);
        user.setTokenVersion(versionOf(user) + 1);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        userMapper.updateById(user);
        audit(AuditLogService.ACTION_RESET, user.getId(), "重置密码：" + user.getUsername());

        ResetPasswordResultVO result = new ResetPasswordResultVO();
        result.setUserId(user.getId());
        result.setUsername(user.getUsername());
        result.setNewPassword(password);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long userId, int status) {
        requireAdmin();
        SysUser user = requireUser(userId);
        if (status == 0 && Objects.equals(user.getId(), UserContext.get().userId())) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "不能停用当前登录账号");
        }
        user.setStatus(status);
        userMapper.updateById(user);
        audit(status == ENABLED ? AuditLogService.ACTION_ENABLE : AuditLogService.ACTION_DISABLE,
                user.getId(), (status == ENABLED ? "启用" : "停用") + "账号：" + user.getUsername());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignRole(Long userId, String role) {
        requireAdmin();
        SysUser user = requireUser(userId);
        UserRoleEnum target = parseRole(role);
        if (user.getStudentId() != null) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "学生账号角色由学籍决定，不能修改");
        }
        if (Objects.equals(user.getId(), UserContext.get().userId())) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "不能修改当前登录账号的角色");
        }
        boolean promoteToAdmin = target == UserRoleEnum.ADMIN && !flag(user.getSysAdmin());
        user.setRole(target.name());
        // 角色变更下一次请求生效：递增令牌版本，旧令牌失效后重新登录即拿到新角色
        user.setTokenVersion(versionOf(user) + 1);
        if (promoteToAdmin) {
            // 与 create 同一口径：改成管理员角色时同步打开管理位，避免建出空账号
            user.setSysAdmin(1);
            user.setSysAdminGrantedBy(UserContext.get().userId());
            user.setSysAdminGrantedAt(LocalDateTime.now());
        }
        userMapper.updateById(user);
        audit(AuditLogService.ACTION_ROLE_ASSIGN, user.getId(),
                "角色调整为：" + target.getLabel() + "（" + user.getUsername() + "）");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BatchOpenResultVO batchOpen(BatchOpenDTO dto) {
        requireAdmin();
        List<String> classCodes = normalizeClasses(dto.getClassCodes());
        List<StuStudent> students = studentMapper.selectList(Wrappers.<StuStudent>lambdaQuery()
                .in(StuStudent::getClassCode, classCodes)
                .eq(StuStudent::getStatus, 1)
                .orderByAsc(StuStudent::getStudentNo));
        if (students.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "所选班级下没有在读学生");
        }
        Set<String> existingUsernames = userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                        .in(SysUser::getUsername, students.stream().map(StuStudent::getStudentNo).toList()))
                .stream().map(SysUser::getUsername).collect(Collectors.toSet());
        Set<Long> existingIds = userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                        .in(SysUser::getId, students.stream().map(StuStudent::getId).toList()))
                .stream().map(SysUser::getId).collect(Collectors.toSet());

        int created = 0;
        List<BatchOpenItemVO> accounts = new ArrayList<>();
        for (StuStudent student : students) {
            if (existingIds.contains(student.getId()) || existingUsernames.contains(student.getStudentNo())) {
                continue;
            }
            String initialPassword = initialPasswordOf(student);
            SysUser user = new SysUser();
            user.setId(student.getId());
            user.setUsername(student.getStudentNo());
            user.setDisplayName(student.getName());
            user.setRole(UserRoleEnum.STU.name());
            user.setStudentId(student.getId());
            user.setPasswordHash(passwordHasher.hash(initialPassword));
            user.setStatus(ENABLED);
            user.setTempGrant(0);
            // 批量开通的学生同样首次登录强制改密
            user.setMustChangePassword(1);
            userMapper.insert(user);
            created++;

            BatchOpenItemVO item = new BatchOpenItemVO();
            item.setStudentId(student.getId());
            item.setStudentNo(student.getStudentNo());
            item.setStudentName(student.getName());
            item.setUsername(student.getStudentNo());
            item.setInitialPassword(initialPassword);
            accounts.add(item);
        }
        audit(AuditLogService.ACTION_BATCH_OPEN, null,
                "批量开通账号：班级 " + classCodes + "，新建 " + created + " 个");
        log.info("批量开通账号 classes={} students={} created={}", classCodes, students.size(), created);

        BatchOpenResultVO result = new BatchOpenResultVO();
        result.setTotalStudents(students.size());
        result.setCreated(created);
        result.setSkipped(students.size() - created);
        result.setAccounts(accounts);
        return result;
    }

    // ------------------------------------------------------------------
    // 系统管理位：授予、收回、转交
    // ------------------------------------------------------------------

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void grantSysAdmin(Long userId, boolean enabled) {
        CurrentUser operator = requireSuperAdmin();
        SysUser target = requireUser(userId);
        requireEnabled(target, "授予或收回系统管理位");

        boolean holding = flag(target.getSysAdmin());
        if (!enabled && flag(target.getSuperAdmin())) {
            // 最高权限必须同时持有系统管理位：先收回会让「唯一持有者」变成一个
            // 无法授权、也无法被转交的空位，因此必须先转交再收回。
            throw new BusinessException(ResultCode.STATE_CONFLICT,
                    "该账号持最高权限，请先转交最高权限，再收回系统管理位");
        }
        if (!enabled && Objects.equals(target.getId(), operator.userId())) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "不能收回当前登录账号的系统管理位");
        }
        if (enabled == holding) {
            // 显式报错而不是静默成功：重复授予会让调用方误以为「刚刚又授了一次」，
            // 而实际没有产生审计记录，事后查不到这次操作。
            throw new BusinessException(ResultCode.STATE_CONFLICT,
                    enabled ? "该账号已持系统管理位" : "该账号未持系统管理位");
        }

        LocalDateTime now = LocalDateTime.now();
        if (enabled) {
            // 授予：走实体更新，授予人与时间同时落库，账号管理页能看出「谁授的、什么时候」
            target.setSysAdmin(1);
            target.setSysAdminGrantedBy(operator.userId());
            target.setSysAdminGrantedAt(now);
            target.setTokenVersion(versionOf(target) + 1);
            userMapper.updateById(target);
        } else {
            // 收回：授予人与时间要清空，实体更新会跳过 null 字段，只能用显式 set
            userMapper.update(null, Wrappers.<SysUser>lambdaUpdate()
                    .set(SysUser::getSysAdmin, 0)
                    .set(SysUser::getSysAdminGrantedBy, null)
                    .set(SysUser::getSysAdminGrantedAt, null)
                    // 授权变更当轮生效：旧令牌下一次请求即失效，重新登录后菜单才有/没有系统管理
                    .set(SysUser::getTokenVersion, versionOf(target) + 1)
                    .eq(SysUser::getId, target.getId()));
        }
        audit(enabled ? AuditLogService.ACTION_ASSIGN : AuditLogService.ACTION_REVOKE,
                target.getId(), (enabled ? "授予" : "收回") + "系统管理位：" + target.getUsername()
                        + "（" + UserRoleEnum.fromCode(target.getRole()).getLabel() + "）");
        log.info("系统管理位变更 id={} enabled={} operator={}", target.getId(), enabled,
                operator.userId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void transferSuperAdmin(Long targetUserId) {
        CurrentUser operator = requireSuperAdmin();
        SysUser current = requireUser(operator.userId());
        SysUser target = requireUser(targetUserId);
        if (Objects.equals(target.getId(), current.getId())) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "不能把最高权限转交给自己");
        }
        requireEnabled(target, "接收最高权限");

        LocalDateTime now = LocalDateTime.now();
        // 先收回原持有人（要清空授予字段，只能显式 set），再给接收方置两位。
        // 两步在同一事务里：任何一步失败都不会留下「两个」或「零个」最高权限。
        userMapper.update(null, Wrappers.<SysUser>lambdaUpdate()
                .set(SysUser::getSysAdmin, 0)
                .set(SysUser::getSuperAdmin, 0)
                .set(SysUser::getSysAdminGrantedBy, null)
                .set(SysUser::getSysAdminGrantedAt, null)
                .set(SysUser::getTokenVersion, versionOf(current) + 1)
                .eq(SysUser::getId, current.getId()));
        target.setSysAdmin(1);
        target.setSuperAdmin(1);
        target.setSysAdminGrantedBy(current.getId());
        target.setSysAdminGrantedAt(now);
        target.setTokenVersion(versionOf(target) + 1);
        userMapper.updateById(target);
        // 双方各记一条：原持有人的令牌过期原因、接收方的权限来源都要能追溯到人
        audit(AuditLogService.ACTION_TRANSFER, current.getId(),
                "转交最高权限：" + current.getUsername() + " → " + target.getUsername());
        audit(AuditLogService.ACTION_TRANSFER, target.getId(),
                "接收最高权限：" + target.getUsername() + " ← " + current.getUsername());
        log.info("最高权限转交 from={} to={}", current.getId(), target.getId());
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private Map<Long, StuStudent> loadStudents(List<SysUser> users) {
        List<Long> ids = users.stream().map(SysUser::getStudentId)
                .filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return studentMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(StuStudent::getId, item -> item));
    }

    private Map<String, String> classNames(Iterable<StuStudent> students) {
        Set<String> codes = new LinkedHashSet<>();
        for (StuStudent student : students) {
            if (!TextUtils.isBlank(student.getClassCode())) {
                codes.add(student.getClassCode());
            }
        }
        if (codes.isEmpty()) {
            return Map.of();
        }
        return classMapper.selectList(Wrappers.<OrgClass>lambdaQuery()
                        .in(OrgClass::getClassCode, codes))
                .stream().collect(Collectors.toMap(OrgClass::getClassCode, OrgClass::getClassName));
    }

    private AccountUserVO toVO(SysUser user, StuStudent student, Map<String, String> classNames,
                               Map<Long, String> granterNames) {
        AccountUserVO vo = new AccountUserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setDisplayName(user.getDisplayName());
        vo.setRole(user.getRole());
        vo.setRoleLabel(UserRoleEnum.fromCode(user.getRole()).getLabel());
        vo.setStudentId(user.getStudentId());
        vo.setStatus(user.getStatus());
        vo.setLastLoginAt(user.getLastLoginAt());
        vo.setSysAdmin(flag(user.getSysAdmin()));
        vo.setSuperAdmin(flag(user.getSuperAdmin()));
        vo.setGrantedAt(user.getSysAdminGrantedAt());
        vo.setGrantedByName(user.getSysAdminGrantedBy() == null
                ? null : granterNames.get(user.getSysAdminGrantedBy()));
        if (student != null) {
            vo.setStudentNo(student.getStudentNo());
            vo.setClassCode(student.getClassCode());
            vo.setClassName(classNames.get(student.getClassCode()));
        }
        return vo;
    }

    /**
     * 授予人展示名：账号管理页要能看出「谁授的」。
     *
     * <p>授予人可能已被删除（外键未级联），取不到就留空，不影响列表返回。</p>
     */
    private Map<Long, String> granterNames(List<SysUser> users) {
        Set<Long> ids = users.stream().map(SysUser::getSysAdminGrantedBy)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getDisplayName));
    }

    private SysUser requireUser(Long userId) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "账号不存在：" + userId);
        }
        return user;
    }

    private StuStudent requireStudent(Long studentId) {
        StuStudent student = studentId == null ? null : studentMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "学生不存在：" + studentId);
        }
        if (student.getStatus() == null || student.getStatus() != 1) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "学生不是在读状态：" + student.getStudentNo());
        }
        return student;
    }

    private SysUser findByUsername(String username, Long excludeId) {
        return userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, username)
                .ne(excludeId != null, SysUser::getId, excludeId)
                .last("limit 1"));
    }

    private UserRoleEnum parseRole(String role) {
        if (TextUtils.isBlank(role)) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "角色不能为空");
        }
        try {
            return UserRoleEnum.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "未知角色：" + role);
        }
    }

    private List<String> normalizeClasses(List<String> raw) {
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        for (String code : raw) {
            if (!TextUtils.isBlank(code)) {
                codes.add(code.trim());
            }
        }
        if (codes.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "请至少选择一个班级");
        }
        if (codes.size() > 20) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "单次最多选择 20 个班级");
        }
        return List.copyOf(codes);
    }

    /** 初始密码：身份证后六位；无身份证时退化为学号后六位。 */
    private String initialPasswordOf(StuStudent student) {
        String idCard = IdCardCrypto.plain(student.getIdCard(), student.getIdCardCipher());
        if (!TextUtils.isBlank(idCard) && idCard.length() >= 6) {
            return idCard.substring(idCard.length() - 6);
        }
        String no = student.getStudentNo();
        return no != null && no.length() >= 6 ? no.substring(no.length() - 6) : randomPassword();
    }

    /** 显式密码必须 8-20 位且至少包含大写、小写、数字、符号中的三类。 */
    private String requireStrongPassword(String password) {
        return PasswordPolicy.validate(password);
    }

    /** 当前令牌版本号，为空按 0 处理（历史数据没有该列时同样成立）。 */
    private int versionOf(SysUser user) {
        return user.getTokenVersion() == null ? 0 : user.getTokenVersion();
    }

    /** 生成满足 8-20 位与三类字符要求的随机密码。 */
    private String randomPassword() {
        List<Character> chars = new ArrayList<>();
        chars.add(UPPERS[RANDOM.nextInt(UPPERS.length)]);
        chars.add(LOWERS[RANDOM.nextInt(LOWERS.length)]);
        chars.add(DIGITS[RANDOM.nextInt(DIGITS.length)]);
        char[] all = (new String(UPPERS) + new String(LOWERS) + new String(DIGITS) + new String(SYMBOLS))
                .toCharArray();
        for (int i = 0; i < 5; i++) {
            chars.add(all[RANDOM.nextInt(all.length)]);
        }
        for (int i = chars.size() - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            Character tmp = chars.get(i);
            chars.set(i, chars.get(j));
            chars.set(j, tmp);
        }
        StringBuilder builder = new StringBuilder(chars.size());
        chars.forEach(builder::append);
        return builder.toString();
    }

    private void requireAdmin() {
        CurrentUser user = UserContext.get();
        if (!user.canManageSystem()) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED, "仅持系统管理位者可以管理账号");
        }
    }

    /** 授权类操作（授予/收回/转交）只认最高权限，被授予者不能转授他人。 */
    private CurrentUser requireSuperAdmin() {
        CurrentUser user = UserContext.get();
        if (!user.canGrantAdmin()) {
            throw new BusinessException(ResultCode.SUPER_ADMIN_REQUIRED);
        }
        return user;
    }

    /** 停用账号既不能接受管理位，也不能交出管理位，否则会留下无人能用的位。 */
    private void requireEnabled(SysUser user, String action) {
        if (user.getStatus() == null || user.getStatus() != ENABLED) {
            throw new BusinessException(ResultCode.STATE_CONFLICT,
                    "账号已停用，不能" + action + "：" + user.getUsername());
        }
    }

    private boolean flag(Integer value) {
        return value != null && value == 1;
    }

    private void audit(String action, Long id, String detail) {
        auditLogService.record(AuditLogService.BIZ_ACCOUNT, AuditLogService.TARGET_USER, id,
                null, null, null, action, detail);
    }
}
