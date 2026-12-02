package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.RefreshToken;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RefreshTokenMapper extends BaseMapper<RefreshToken> {

    @Select("""
            SELECT rt.id, rt.user_id, rt.token, rt.expires_at, rt.created_at
            FROM refresh_tokens rt WHERE rt.token = #{token} LIMIT 1
            """)
    RefreshToken findByToken(@Param("token") String token);

    @Delete("DELETE FROM refresh_tokens WHERE expires_at < NOW()")
    int deleteExpired();

    @Delete("DELETE FROM refresh_tokens WHERE user_id = #{userId}")
    int deleteByUserId(@Param("userId") Long userId);

    @Delete("DELETE FROM refresh_tokens WHERE token = #{token}")
    int deleteByToken(@Param("token") String token);
}
