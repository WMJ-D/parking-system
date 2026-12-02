package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.Spot;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SpotMapper extends BaseMapper<Spot> {

    @Select("""
            SELECT * FROM spots
            WHERE vehicle_id=(SELECT id FROM vehicles WHERE plate_no=#{plateNo})
              AND status='free' LIMIT 1
            """)
    Spot findFreeFixedByPlate(@Param("plateNo") String plateNo);

    @Select("SELECT * FROM spots WHERE status='free' AND stype=#{stype} ORDER BY RAND() LIMIT 1")
    Spot findRandomFreeByType(@Param("stype") String stype);

    @Select("SELECT * FROM spots WHERE status='free' ORDER BY RAND() LIMIT 1")
    Spot findRandomFree();
}
