package com.college.growth.review.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.review.mapper.ReviewTaskMapper;
import com.college.growth.review.service.impl.ReviewTaskServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 待审列表的数据范围守卫。
 *
 * <p>这里只验证「谁能进」这一层：查询范围细节在 {@code ProfileWorkflowServiceTest}
 * 与 XML 测试里覆盖。系统管理位是被授予的<b>系统</b>能力，不该把审核工作台打开，
 * 否则持位学生会看到全院待审内容。</p>
 */
@ExtendWith(MockitoExtension.class)
class ReviewTaskScopeTest {

    private static final String YEAR = "2025-2026-1";

    @Mock
    private ReviewTaskMapper reviewTaskMapper;

    @Mock
    private OrgClassMapper orgClassMapper;

    private ReviewTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ReviewTaskServiceImpl(reviewTaskMapper, orgClassMapper);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("学生持系统管理位：仍无权查看待审列表")
    void listTasksRejectsStudentHoldingSysAdmin() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false, true, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listTasks(null, null, null, YEAR, 1L, 20L));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
        verifyNoInteractions(reviewTaskMapper);
    }

    @Test
    @DisplayName("查阅员：无权查看待审列表")
    void listTasksRejectsViewer() {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listTasks(null, null, null, YEAR, 1L, 20L));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
        verifyNoInteractions(reviewTaskMapper);
    }
}
