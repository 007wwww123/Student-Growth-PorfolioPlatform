package com.college.growth.ai.controller;

import com.college.growth.ai.common.AiConstants;
import com.college.growth.ai.service.AiService;
import com.college.growth.ai.vo.AiResumeVO;
import com.college.growth.ai.vo.AiSummaryVO;
import com.college.growth.common.result.Result;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 生成接口。
 *
 * <p>两个端点都是 GET：它们不改变任何业务数据，返回的是一段可直接展示的文本；
 * 查阅员只读网关只放行 GET，用 POST 反而要让「总结」去申请白名单，
 * 把只读角色与写入口混在一起。</p>
 *
 * <p>身份与数据范围全部由服务端按登录态判断，请求里只有学年与可选的班级筛选，
 * 没有「studentId」参数——学生简历永远是本人，堵死「换个 ID 生成别人简历」。</p>
 */
@RestController
@RequestMapping(AiConstants.API_BASE_PATH)
public class AiController {

    private static final MediaType DOCX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    /** 学生生成本人简历。 */
    @GetMapping("/resume")
    public Result<AiResumeVO> resume(@RequestParam(required = false) String academicYear) {
        return Result.success(aiService.resume(academicYear));
    }

    /** 学生生成本人简历并下载 Word 文档。 */
    @GetMapping("/resume/docx")
    public ResponseEntity<byte[]> resumeDocx(@RequestParam(required = false) String academicYear) {
        AiService.ResumeDocx file = aiService.resumeDocx(academicYear);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(DOCX)
                .body(file.bytes());
    }

    /** 辅导员 / 查阅员 / 持授权管理员生成范围内现状总结。 */
    @GetMapping("/summary")
    public Result<AiSummaryVO> summary(@RequestParam(required = false) String academicYear,
                                       @RequestParam(required = false) String classCode) {
        return Result.success(aiService.summary(academicYear, classCode));
    }
}
