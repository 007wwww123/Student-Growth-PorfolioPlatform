package com.college.growth.student.vo;

import lombok.Data;

/**
 * 可选学生（选择器 / 全院学生列表共用）。
 *
 * <p>只带导航与筛选需要的字段：学生 ID（板块详情的路径参数）、姓名、学号，
 * 以及班级、专业、学院等组织归属。不带身份证、联系方式等档案内容——选择器是导航，
 * 不是数据视图，任何一个多余字段都会把敏感信息铺到列表接口上。</p>
 */
@Data
public class StudentOptionVO {

    /** 学生 ID，与 {@code arc_profile.student_id} 同口径，直接用于 {@code /sections/{code}/{studentId}}。 */
    private Long studentId;

    /** 姓名。 */
    private String studentName;

    /** 学号。 */
    private String studentNo;

    /** 班级编码，如 {@code RJ2401}。 */
    private String classCode;

    /** 班级名称，如 {@code 软件2401}；班级主数据缺失时回落为班级编码。 */
    private String className;

    /** 专业名称，如 {@code 软件工程}；班级未挂专业时为空。 */
    private String majorName;

    /** 学院编码，如 {@code ZJGCS}；班级未挂学院时为空。 */
    private String collegeCode;

    /** 学院名称，如 {@code 卓越工程师学院}；班级未挂学院时为空。 */
    private String collegeName;

    /** 年级，四位年份；班级主数据缺失时为空。 */
    private Integer gradeYear;
}
