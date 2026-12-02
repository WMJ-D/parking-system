package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.Zone;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ZoneMapper extends BaseMapper<Zone> {

    @Select("""
            SELECT z.id, z.name, z.remark, COUNT(s.id) spot_count, SUM(s.status='free') free_count
            FROM zones z LEFT JOIN spots s ON s.zone_id=z.id
            GROUP BY z.id ORDER BY z.id
            """)
    List<Map<String, Object>> listWithSpotCount();

    @Select("SELECT * FROM zones WHERE name = #{name} LIMIT 1")
    Zone findByName(@Param("name") String name);
}
