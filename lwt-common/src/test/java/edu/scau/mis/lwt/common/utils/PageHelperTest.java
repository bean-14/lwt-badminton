package edu.scau.mis.lwt.common.utils;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PageHelperTest {

    @Test
    void calculatesPages() {
        PageHelper<String> page = new PageHelper<>(1, 10, 23L, List.of("a"));
        assertEquals(3, page.getPages());
        assertEquals(0, new PageHelper<>(1, 0, 0L, List.of()).getPages());
        assertEquals(1, new PageHelper<>(1, 10, 1L, List.of()).getPages());
    }
}
