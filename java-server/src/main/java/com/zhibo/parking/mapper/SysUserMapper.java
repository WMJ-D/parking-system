package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("SELECT * FROM users WHERE username = #{username} LIMIT 1")
    SysUser findByUsername(String username);
}
