package com.chenglian.scm.system.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocSeqMapper {

    @Insert("INSERT INTO sys_doc_seq (prefix, biz_date, current_no) VALUES (#{prefix}, #{date}, LAST_INSERT_ID(1)) "
            + "ON DUPLICATE KEY UPDATE current_no = LAST_INSERT_ID(current_no + 1)")
    int bump(@Param("prefix") String prefix, @Param("date") String date);

    @Select("SELECT LAST_INSERT_ID()")
    int lastId();
}
