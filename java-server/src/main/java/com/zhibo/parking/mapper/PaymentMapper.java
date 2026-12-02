package com.zhibo.parking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhibo.parking.entity.Payment;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PaymentMapper extends BaseMapper<Payment> {
}
