package com.zhibo.parking.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface BizQueryMapper {

    List<Map<String, Object>> listSpots(@Param("zoneId") String zoneId,
                                        @Param("status") String status,
                                        @Param("keyword") String keyword,
                                        @Param("limit") int limit,
                                        @Param("offset") int offset);

    long countSpots(@Param("zoneId") String zoneId,
                    @Param("status") String status,
                    @Param("keyword") String keyword);

    List<Map<String, Object>> listSpotMap();

    List<Map<String, Object>> listRecords(@Param("status") String status,
                                          @Param("keyword") String keyword,
                                          @Param("start") String start,
                                          @Param("end") String end,
                                          @Param("limit") int limit,
                                          @Param("offset") int offset);

    long countRecords(@Param("status") String status,
                      @Param("keyword") String keyword,
                      @Param("start") String start,
                      @Param("end") String end);

    List<Map<String, Object>> listPayments(@Param("limit") int limit, @Param("offset") int offset);

    List<Map<String, Object>> debtSummary();

    List<Map<String, Object>> debtDetail(@Param("plateNo") String plateNo);

    List<Map<String, Object>> incomeDaily(@Param("month") String month);

    Map<String, Object> incomeSum(@Param("month") String month);

    Map<String, Object> spotStat();

    List<Map<String, Object>> spotTypeStat();

    List<Map<String, Object>> trend7d();

    List<Map<String, Object>> expireSoon();

    List<Map<String, Object>> longStay();

    Map<String, Object> todayFeeMix();

    Map<String, Object> debtOverview();

    Map<String, Object> todayAvgHours();
}
