package com.scm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.mybatis.spring.annotation.MapperScan;

@SpringBootApplication
@MapperScan("com.scm.mapper")
public class ScmApplication {
  public static void main(String[] args) { SpringApplication.run(ScmApplication.class, args); }
}
