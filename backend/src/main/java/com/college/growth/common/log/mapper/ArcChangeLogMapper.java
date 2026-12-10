package com.college.growth.common.log.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.college.growth.common.log.entity.ArcChangeLog;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 变更日志数据访问。 */
@Mapper
public interface ArcChangeLogMapper extends BaseMapper<ArcChangeLog> {

    /**
     * 批量插入变更日志（一次数据库往返）。
     *
     * <p>只用于同一个业务动作内连续产生的多条日志（例如一次主数据同步补 7 个字段），
     * 调用方必须与业务处于同一事务：日志写失败要整体回滚，不接受「值改了、日志没写」。</p>
     *
     * @param rows 待插入日志，不能为空；主键由调用方预先赋值（雪花 ID）
     * @return 实际插入行数
     */
    int insertBatch(@Param("rows") List<ArcChangeLog> rows);
}
