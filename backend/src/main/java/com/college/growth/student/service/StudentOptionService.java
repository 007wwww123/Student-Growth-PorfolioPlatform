package com.college.growth.student.service;

import com.college.growth.student.vo.StudentOptionVO;
import java.util.List;

/**
 * 辅导员端「选择学生档案」的候选学生查询。
 *
 * <p>六大板块详情的路径参数是 {@code studentId}，但辅导员登录后只有 {@code userId}，
 * 页面必须先拿到「我班上有哪些学生」才能确定看谁的档案。本接口只解决这一步，
 * 不返回任何档案内容。</p>
 */
public interface StudentOptionService {

    /**
     * 查询当前登录人可选的学生。
     *
     * @param classCode 班级编码；为空表示数据范围内的全部班级
     * @param keyword   姓名或学号模糊匹配；为空表示不筛
     * @return 按班级、学号排序的学生清单；数据范围内没有学生时返回空列表
     */
    List<StudentOptionVO> listOptions(String classCode, String keyword);

    /**
     * 查询学生在档案里出现过的学年，按学年倒序。
     *
     * <p>导入与建档都按学年落 {@code arc_profile}，而学年的口径由服务端决定
     * （导入用当前学年，建档可指定学年）。前端打开板块时必须按学生<b>实际有档案的学年</b>
     * 取数：写死某个学年会让刚导入的学生「有档案但页面空白」，看起来像导入没成功。</p>
     *
     * <p>数据范围与板块详情一致，由 {@code StudentClassService} 在服务端收口；
     * 没有任何档案时返回空列表，由调用方回落到当前学年。</p>
     *
     * @param studentId 学生 ID
     * @return 学年清单，倒序；无档案时为空列表
     */
    List<String> listAcademicYears(Long studentId);
}
