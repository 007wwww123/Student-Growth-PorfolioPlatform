package com.college.growth.ai.service;

import com.college.growth.ai.vo.AiResumeVO;
import com.college.growth.ai.vo.AiSummaryVO;

/** AI 生成能力：学生简历与教师/教务现状总结。 */
public interface AiService {

    /** 学生生成本人简历。 */
    AiResumeVO resume(String academicYear);

    /** 学生生成本人简历并渲染为 Word 文档。 */
    ResumeDocx resumeDocx(String academicYear);

    /** 辅导员 / 查阅员 / 持授权管理员生成范围内现状总结。 */
    AiSummaryVO summary(String academicYear, String classCode);

    /** Word 文档字节与下载文件名。 */
    record ResumeDocx(byte[] bytes, String fileName) {
    }
}
