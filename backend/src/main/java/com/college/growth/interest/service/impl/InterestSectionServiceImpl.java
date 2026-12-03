package com.college.growth.interest.service.impl;

import com.college.growth.basic.vo.FieldMetaVO;
import com.college.growth.common.field.FieldValues;
import com.college.growth.common.profile.service.SectionFormService;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.interest.dto.InterestSectionSaveDTO;
import com.college.growth.interest.service.InterestSectionService;
import com.college.growth.interest.vo.InterestSectionVO;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import static com.college.growth.common.enums.SectionCodeEnum.INTEREST;

@Service
@RequiredArgsConstructor
public class InterestSectionServiceImpl implements InterestSectionService {
    private final SectionFormService forms;

    @Override
    public InterestSectionVO detail(Long studentId, String academicYear) {
        String year = AcademicYearUtils.resolve(academicYear);
        var form = forms.detail(studentId, year, INTEREST);
        var vo = new InterestSectionVO();
        vo.setStudentId(studentId);
        vo.setAcademicYear(year);
        vo.setSectionCode(INTEREST.name());
        vo.setSectionName(INTEREST.getLabel());
        vo.setStatus(form.status());
        vo.setFields(form.fields());
        List<FieldMetaVO> metas = new ArrayList<>(form.fieldMeta());
        // 旧兴趣标签只读保留：有历史值才展示，新档案不显示空的「（历史标签）」字段。
        if (FieldValues.isEmpty(form.fields().get("hobbies"))) {
            metas.removeIf(meta -> "hobbies".equals(meta.getKey()));
        }
        vo.setFieldMeta(metas);
        vo.setEditable(form.editable());
        return vo;
    }

    @Override
    public void save(Long studentId, InterestSectionSaveDTO dto) {
        forms.save(studentId, dto.getAcademicYear(), INTEREST, dto.getFields());
    }

    @Override
    public void submit(Long studentId, String academicYear) {
        forms.submit(studentId, academicYear, INTEREST);
    }

    @Override
    public void withdraw(Long studentId, String academicYear) {
        forms.withdraw(studentId, academicYear, INTEREST);
    }
}
