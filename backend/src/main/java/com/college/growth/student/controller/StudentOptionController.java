package com.college.growth.student.controller;

import com.college.growth.common.result.Result;
import com.college.growth.student.service.StudentOptionService;
import com.college.growth.student.vo.StudentOptionVO;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学生选择 / 全院学生列表接口。
 *
 * <p>六大板块详情以 {@code studentId} 为路径参数，辅导员与查阅员登录后没有这个 ID，
 * 因此先由本接口给出可选学生，页面选定后再加载板块内容。
 * 这里只返回导航与筛选所需的最小字段，不返回任何档案值。</p>
 *
 * <p>数据范围由服务端按登录身份收口：辅导员只看带班，查阅员可看全院，
 * 管理员需持临时授权，学生只回本人；无权时 {@code EC-40302}。前端不传「看谁的数据」。</p>
 */
@RestController
@RequestMapping("/students")
public class StudentOptionController {

    private final StudentOptionService studentOptionService;

    public StudentOptionController(StudentOptionService studentOptionService) {
        this.studentOptionService = studentOptionService;
    }

    /**
     * 可选学生清单。
     *
     * @param classCode 班级编码；为空表示数据范围内全部班级
     * @param keyword   姓名或学号模糊匹配；前后空格会被去掉
     */
    @GetMapping("/options")
    public Result<List<StudentOptionVO>> options(
            @RequestParam(required = false) String classCode,
            @RequestParam(required = false) String keyword) {
        return Result.success(studentOptionService.listOptions(classCode, keyword));
    }

    /**
     * 学生有档案的学年，倒序。
     *
     * <p>前端打开某个板块时用它决定「读哪一学年」：导入按当前学年落档，
     * 写死学年会让刚导入的学生出现「有档案但页面空白」。没有档案时返回空列表，
     * 前端回落到当前学年，由板块详情给出「该学年暂无档案」的提示。</p>
     *
     * <p>数据范围与板块详情一致，服务端按登录身份收口；越权时 {@code EC-40302}。</p>
     */
    @GetMapping("/{studentId}/years")
    public Result<List<String>> academicYears(@PathVariable Long studentId) {
        return Result.success(studentOptionService.listAcademicYears(studentId));
    }
}
