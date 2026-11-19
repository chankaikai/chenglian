package com.chenglian.scm.system.controller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 个人信息打码（同包访问包级静态方法） */
class ProfileMaskTest {

    @Test
    void phoneKeepsFirstThreeAndLastFour() {
        assertEquals("138****1111", ProfileController.maskPhone("13800001111"));
        assertEquals("123", ProfileController.maskPhone("123"));
        assertNull(ProfileController.maskPhone(null));
    }

    @Test
    void addressIsMaskedAndNeverLeaksTail() {
        String m = ProfileController.maskAddr("北京市朝阳区建设路88号");
        assertTrue(m.endsWith("********"));
        assertFalse(m.contains("88号"));
        assertEquals("abc", ProfileController.maskAddr("abc"));
    }
}
