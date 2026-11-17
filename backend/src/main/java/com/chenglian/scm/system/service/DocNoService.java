package com.chenglian.scm.system.service;

import com.chenglian.scm.system.mapper.DocSeqMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 单据编号生成：前缀 + yyyyMMdd + 3位流水，如 PR20261106001 */
@Service
@RequiredArgsConstructor
public class DocNoService {

    private final DocSeqMapper mapper;

    @Transactional
    public String next(String prefix) {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        mapper.bump(prefix, date);
        int no = mapper.lastId();
        return prefix + date + String.format("%03d", no);
    }
}
