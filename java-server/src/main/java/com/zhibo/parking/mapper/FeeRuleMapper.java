package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.FeeRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FeeRuleMapper extends BaseMapper<FeeRule> {

    @Select("SELECT * FROM fee_rules ORDER BY id LIMIT 1")
    FeeRule findDefault();
}
