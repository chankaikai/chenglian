package com.chenglian.scm.message;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_message")
public class SysMessage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String title;
    private String content;
    /** INFO / WARN / URGENT */
    private String level;
    private String docType;
    private Long docId;
    private String docNo;
    private Integer readFlag;
    private LocalDateTime createdAt;
}
