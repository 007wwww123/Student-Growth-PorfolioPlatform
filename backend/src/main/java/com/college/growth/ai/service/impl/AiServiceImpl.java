package com.college.growth.ai.service.impl;

import com.college.growth.ai.client.AiClient;
import com.college.growth.ai.config.AiProperties;
import com.college.growth.ai.service.AiGuard;
import com.college.growth.ai.service.AiPrompts;
import com.college.growth.ai.service.AiService;
import com.college.growth.ai.service.ResumeDataCollector;
import com.college.growth.ai.service.ResumeDocxRenderer;
import com.college.growth.ai.service.ResumeDocument;
import com.college.growth.ai.service.ResumeFacts;
import com.college.growth.ai.vo.AiResumeVO;
import com.college.growth.ai.vo.AiSummaryVO;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.common.util.TextUtils;
import com.college.growth.dashboard.service.DashboardService;
import com.college.growth.dashboard.vo.DashboardOverviewVO;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;

/**
 * AI 能力编排：范围校验 → 事实采集 → 提示词 → 缓存/配额 → 调用模型。
 *
 * <p>权限判断放在最前面：AI 只是表达层，不能成为绕过数据范围的新入口。
 * 学生只能生成自己的简历；总结只对辅导员、查阅员与持临时授权的管理员开放，
 * 具体范围继续由 {@link DashboardService} 按角色收口。</p>
 *
 * <p>缓存按提示词哈希命中：同一份档案在缓存期内重复点击不重复计费；
 * 档案一改，提示词变化，自然重新生成。命中缓存不占配额。</p>
 */
@Service
public class AiServiceImpl implements AiService {

    private static final DateTimeFormatter GENERATED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AiProperties properties;

    private final AiClient aiClient;

    private final AiGuard guard;

    private final ResumeDataCollector resumeDataCollector;

    private final ResumeDocxRenderer docxRenderer;

    private final DashboardService dashboardService;

    public AiServiceImpl(AiProperties properties, AiClient aiClient, AiGuard guard,
                         ResumeDataCollector resumeDataCollector,
                         ResumeDocxRenderer docxRenderer, DashboardService dashboardService) {
        this.properties = properties;
        this.aiClient = aiClient;
        this.guard = guard;
        this.resumeDataCollector = resumeDataCollector;
        this.docxRenderer = docxRenderer;
        this.dashboardService = dashboardService;
    }

    @Override
    public AiResumeVO resume(String academicYear) {
        ResumeGeneration generation = buildResume(academicYear);

        AiResumeVO vo = new AiResumeVO();
        vo.setStudentId(generation.studentId());
        vo.setAcademicYear(generation.academicYear());
        vo.setModel(properties.getModel());
        vo.setCached(generation.generated().cached());
        vo.setGeneratedAt(LocalDateTime.now().format(GENERATED_AT));
        vo.setContent(generation.generated().content());
        vo.setLead(generation.document().lead());
        vo.setBasics(generation.document().basics().stream().map(this::basicField).toList());
        vo.setSections(generation.document().sections().stream().map(this::section).toList());
        return vo;
    }

    @Override
    public ResumeDocx resumeDocx(String academicYear) {
        ResumeGeneration generation = buildResume(academicYear);
        String studentNo = generation.facts().header().get("学号");
        String suffix = TextUtils.isBlank(studentNo) ? String.valueOf(generation.studentId()) : studentNo.trim();
        byte[] bytes = docxRenderer.render(generation.document());
        return new ResumeDocx(bytes, "resume-" + suffix + ".docx");
    }

    /** 简历生成共用流程：角色 → 配置 → 采集 → 提示词 → 缓存/配额/模型。 */
    private ResumeGeneration buildResume(String academicYear) {
        CurrentUser user = UserContext.get();
        if (!user.isStudent() || user.userId() == null || user.userId() <= 0) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED, "仅学生本人可生成个人简历");
        }
        // 权限先于配置：未授权的人不应从错误码里得知 AI 是否已配置
        requireConfigured();

        String year = AcademicYearUtils.resolve(academicYear);
        ResumeFacts facts = resumeDataCollector.collect(user.userId(), year);
        if (facts.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_MISSING,
                    "档案内容不足，请先填写学业发展、兴趣特长或职业规划后再生成简历");
        }

        AiPrompts.Prompt prompt = AiPrompts.resume(facts);
        Generated generated = generate(prompt, user.userId());
        ResumeDocument document = ResumeDocument.parse(generated.content(), facts);
        return new ResumeGeneration(user.userId(), year, facts, generated, document);
    }

    @Override
    public AiSummaryVO summary(String academicYear, String classCode) {
        CurrentUser user = UserContext.get();
        if (user.isStudent()) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED, "学生无权生成学院或班级现状总结");
        }
        if (!user.canReadBusinessData()) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED,
                    "管理员默认无业务数据权限，请先申请临时授权");
        }
        // 权限先于配置：未授权的人不应从错误码里得知 AI 是否已配置
        requireConfigured();

        DashboardOverviewVO overview = dashboardService.overview(academicYear, classCode);
        if (overview.getStudentTotal() <= 0) {
            throw new BusinessException(ResultCode.PARAM_MISSING,
                    "当前范围本学年还没有建档学生，暂不能生成现状总结");
        }

        AiPrompts.Prompt prompt = AiPrompts.summary(overview);
        Generated generated = generate(prompt, user.userId());

        AiSummaryVO vo = new AiSummaryVO();
        vo.setAcademicYear(overview.getAcademicYear());
        vo.setScopeLabel(overview.getScopeLabel());
        vo.setModel(properties.getModel());
        vo.setCached(generated.cached());
        vo.setGeneratedAt(LocalDateTime.now().format(GENERATED_AT));
        vo.setContent(generated.content());
        return vo;
    }

    /** 一次生成结果：正文 + 是否来自缓存（命中时不占配额）。 */
    private record Generated(String content, boolean cached) {
    }

    /** 简历生成上下文：Word 导出要复用同一份事实、正文与结构化结果。 */
    private record ResumeGeneration(Long studentId, String academicYear, ResumeFacts facts,
                                    Generated generated, ResumeDocument document) {
    }

    /** 缓存优先，未命中才占配额并调用模型。 */
    private Generated generate(AiPrompts.Prompt prompt, Long userId) {
        String system = prompt.system();
        String user = limit(prompt.user());
        // 模型也参与缓存键：切换 AI_MODEL 后不应继续命中旧模型的结果
        String cacheKey = guard.digest(properties.getModel() + "\n" + system + "\n" + user);

        String cached = guard.cached(cacheKey);
        if (cached != null && !cached.isBlank()) {
            return new Generated(cached, true);
        }

        guard.acquire(userId);
        String content = aiClient.complete(system, user);
        guard.remember(cacheKey, content);
        return new Generated(content, false);
    }

    /** 输入长度上限：截断只影响极端长档案，正常本科档案远低于阈值。 */
    private String limit(String prompt) {
        int max = Math.max(1000, properties.getMaxInputChars());
        return prompt.length() <= max ? prompt : prompt.substring(0, max);
    }

    private AiResumeVO.BasicField basicField(ResumeDocument.BasicField source) {
        AiResumeVO.BasicField target = new AiResumeVO.BasicField();
        target.setLabel(source.label());
        target.setValue(source.value());
        return target;
    }

    private AiResumeVO.Section section(ResumeDocument.Section source) {
        AiResumeVO.Section target = new AiResumeVO.Section();
        target.setTitle(source.title());
        target.setBlocks(source.blocks().stream().map(this::block).toList());
        return target;
    }

    private AiResumeVO.Block block(ResumeDocument.Block source) {
        AiResumeVO.Block target = new AiResumeVO.Block();
        target.setPeriod(source.period());
        target.setOrganization(source.organization());
        target.setRole(source.role());
        target.setLines(source.lines().stream().map(this::line).toList());
        return target;
    }

    private AiResumeVO.Line line(ResumeDocument.Line source) {
        AiResumeVO.Line target = new AiResumeVO.Line();
        target.setText(source.text());
        target.setBullet(source.bullet());
        return target;
    }

    private void requireConfigured() {
        if (!properties.isAvailable()) {
            throw new BusinessException(ResultCode.AI_DISABLED, "AI 能力未启用或未配置，请联系管理员");
        }
    }
}
