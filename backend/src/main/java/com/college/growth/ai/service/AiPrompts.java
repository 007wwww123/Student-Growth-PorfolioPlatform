package com.college.growth.ai.service;

import com.college.growth.dashboard.vo.ClassProgressVO;
import com.college.growth.dashboard.vo.DashboardOverviewVO;
import com.college.growth.dashboard.vo.SectionProgressVO;
import java.math.BigDecimal;

/**
 * 提示词构造。
 *
 * <p>所有提示词都把「资料」和「要求」分开：模型只被允许改写给定事实，
 * 不允许补充、外推或计算。数字全部由后端算好，模型只负责组织语言——
 * 这是教务场景的硬约束，模型算错一个完成率比不生成更糟。</p>
 *
 * <p>本类不依赖 Spring，便于单测逐字断言提示词里出现/不出现哪些内容。</p>
 */
public final class AiPrompts {

    /** 一段完整提示词。 */
    public record Prompt(String system, String user) {
    }

    private static final String RESUME_SYSTEM = """
            你是一名高校就业指导老师，擅长把学生的成长档案整理成真实、简洁、适合实习与校招投递的中文简历。
            必须遵守：
            1. 只使用用户提供的资料，不得编造、夸大或补充资料中没有的经历、荣誉、数字；
            2. 资料不足的部分写“（待补充）”，不要猜测；
            3. 不要输出或推断身份证号、手机号、邮箱等联系方式；
            4. 不要输出“个人简历”抬头、姓名抬头或一句话定位，直接从“基本信息”段开始；
            5. 严格按以下顺序输出 6 个段落，每个段名单独占一行，不加序号、井号或方括号：
               基本信息、教育背景、实习经历、校园经历、技能证书、自我评价；
               资料不足的段落保留段名并写“· （待补充）”，不要省略段名；
            6. 基本信息用“字段名：值”一行一个，只写资料中已有的字段（如姓名、民族、籍贯、专业、班级），
               不要编造出生年月、身高、政治面貌等资料里没有的字段；
            7. 教育背景、实习经历、校园经历中每段经历的第一行写“时间　单位　角色”，
               时间与单位、单位与角色之间用两个全角空格分隔；其后的职责、课程或成果条目用“· ”引出；
               技能证书与自我评价用普通短句或段落，不加圆点；
            8. 输出纯文本，不要使用 #、**、表格等 Markdown 语法；
            9. 全文不超过 900 字，语言平实，避免空泛形容词堆砌。
            """;

    private static final String SUMMARY_SYSTEM = """
            你是学院教务与学生工作办公室的数据分析助手，负责把统计数字写成可读的现状总结。
            必须遵守：
            1. 只能引用用户提供的统计数字，不得编造、外推、换算或把不同口径相加；
            2. 用户没有给出的指标一律写“暂无数据”，不要自行推算；
            3. 不输出任何学生个人身份信息（姓名、学号、身份证号、手机号等）；
            4. 输出纯文本（不要使用 #、**、表格等 Markdown 语法），用“一、”“二、”分段，条目用“· ”引出；
            5. 全文 300–500 字，建议要具体到责任人/动作，不要写“加强重视”这类空话。
            """;

    private AiPrompts() {
    }

    /** 学生简历提示词。 */
    public static Prompt resume(ResumeFacts facts) {
        String user = "以下是一名学生的成长档案资料（已脱敏），请据此生成简历：\n\n"
                + facts.toPromptText();
        return new Prompt(RESUME_SYSTEM, user);
    }

    /** 学院 / 班级现状总结提示词。 */
    public static Prompt summary(DashboardOverviewVO overview) {
        return new Prompt(SUMMARY_SYSTEM, summaryFacts(overview));
    }

    /**
     * 把看板聚合结果渲染成「事实清单」。
     *
     * <p>刻意只给聚合值，不给学生名单：总结需要的是趋势与结构，名单既不必要，
     * 又会把个人信息带进外部模型。</p>
     */
    static String summaryFacts(DashboardOverviewVO overview) {
        StringBuilder text = new StringBuilder();
        text.append("统计学年：").append(safe(overview.getAcademicYear())).append('\n');
        text.append("统计范围：").append(safe(overview.getScopeLabel())).append('\n');
        text.append("建档学生：").append(overview.getStudentTotal()).append(" 人\n");
        text.append("六板块全部完成：").append(overview.getCompletedStudents()).append(" 人（完成率 ")
                .append(rate(overview.getCompletionRate())).append("%）\n");
        text.append("待审核板块：").append(overview.getPendingReview()).append(" 个\n");
        text.append("当前被退回板块：").append(overview.getReturnedProfiles()).append(" 个（退回率 ")
                .append(rate(overview.getReturnedRate())).append("%）\n");
        text.append("草稿板块：").append(overview.getDraftProfiles()).append(" 个\n");
        text.append("平均审核时长：").append(hours(overview.getAverageReviewHours(),
                overview.getReviewedProfiles())).append('\n');

        text.append("\n六板块完成情况：\n");
        if (overview.getSections() == null || overview.getSections().isEmpty()) {
            text.append("- 暂无数据\n");
        } else {
            for (SectionProgressVO section : overview.getSections()) {
                int done = section.getApproved() + section.getLocked();
                text.append("- ").append(safe(section.getSectionName()))
                        .append("：建档 ").append(section.getStudentCount()).append(" 人")
                        .append("，完成 ").append(done).append(" 人（")
                        .append(rate(section.getCompletionRate())).append("%）")
                        .append("，待审 ").append(section.getSubmitted())
                        .append("，退回 ").append(section.getReturned())
                        .append("，草稿 ").append(section.getDraft())
                        .append('\n');
            }
        }

        text.append("\n班级完成情况：\n");
        if (overview.getClasses() == null || overview.getClasses().isEmpty()) {
            text.append("- 暂无数据\n");
        } else {
            for (ClassProgressVO row : overview.getClasses()) {
                text.append("- ").append(safe(row.getClassName())).append("（").append(row.getStudentTotal())
                        .append(" 人）：完成 ").append(row.getCompletedStudents())
                        .append("（").append(rate(row.getCompletionRate())).append("%）")
                        .append("，待审 ").append(row.getPendingReview())
                        .append("，退回率 ").append(rate(row.getReturnedRate())).append("%")
                        .append("，平均审核 ").append(hours(row.getAverageReviewHours(), row.getReviewedProfiles()))
                        .append('\n');
            }
        }
        return text.toString().trim();
    }

    private static String hours(BigDecimal value, int samples) {
        if (samples <= 0 || value == null) {
            return "暂无数据（样本 0 份）";
        }
        return value + " 小时（样本 " + samples + " 份）";
    }

    private static String rate(BigDecimal value) {
        return value == null ? "0.0" : value.toPlainString();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
