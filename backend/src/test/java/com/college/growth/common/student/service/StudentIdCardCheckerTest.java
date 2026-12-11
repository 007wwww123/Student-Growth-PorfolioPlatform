package com.college.growth.common.student.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.college.growth.common.security.IdCardCrypto;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 身份证查重：SQL 必须同时覆盖哈希列与历史明文列。 */
class StudentIdCardCheckerTest {

    static {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, StuStudent.class);
    }

    @Test
    @DisplayName("query covers id_card_hash and the legacy plaintext column")
    void queryCoversHashAndPlaintext() {
        StuStudentMapper mapper = mock(StuStudentMapper.class);
        String raw = "32010220020101103x";
        String normalized = IdCardCrypto.normalize(raw);
        java.util.List<AbstractWrapper<?, ?, ?>> captured = new java.util.ArrayList<>();
        when(mapper.selectList(any())).thenAnswer(invocation -> {
            captured.add(invocation.getArgument(0));
            return List.of();
        });

        Map<String, StuStudent> conflicts = new StudentIdCardChecker(mapper).findConflicts(List.of(raw));

        assertTrue(conflicts.isEmpty());
        assertTrue(captured.size() == 1);
        AbstractWrapper<?, ?, ?> wrapper = captured.get(0);
        String segment = wrapper.getSqlSegment().toLowerCase(Locale.ROOT);
        assertTrue(segment.contains("id_card_hash"), segment);
        assertTrue(segment.contains("id_card in"), segment);
        assertTrue(segment.contains(" or "), segment);
        // 双候选：原始值与小写 x 规范化后各算一个哈希，否则历史数据对不上
        java.util.Collection<Object> params = wrapper.getParamNameValuePairs().values();
        assertTrue(params.contains(IdCardCrypto.hash(raw)), params.toString());
        assertTrue(params.contains(IdCardCrypto.hash(normalized)), params.toString());
    }
}
