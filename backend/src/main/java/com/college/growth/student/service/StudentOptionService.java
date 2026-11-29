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
}
