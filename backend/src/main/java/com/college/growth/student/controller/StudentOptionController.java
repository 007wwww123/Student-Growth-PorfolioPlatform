package com.college.growth.student.controller;

import com.college.growth.common.result.Result;
import com.college.growth.student.service.StudentOptionService;
import com.college.growth.student.vo.StudentOptionVO;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 辅导员端学生选择接口。
 *
 * <p>六大板块详情以 {@code studentId} 为路径参数，辅导员登录后没有这个 ID，
 * 因此先由本接口给出「我班上有哪些学生」，页面选定后再加载板块内容。
 * 这里只返回导航所需的最小字段，不返回任何档案值。</p>
 *
 * <p>数据范围由服务端按登录身份收口：辅导员只看带班，管理员需持临时授权，
 * 学生只回本人；无权时 {@code EC-40302}。前端不传「看谁的数据」。</p>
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
}
