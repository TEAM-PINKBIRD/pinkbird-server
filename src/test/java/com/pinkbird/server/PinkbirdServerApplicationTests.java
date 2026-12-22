package com.pinkbird.server;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** 외부 MySQL 없이 애플리케이션 초기화를 검증한다. */
@SpringBootTest
@ActiveProfiles("test")
class PinkbirdServerApplicationTests {

    /** Spring 컨텍스트가 정상적으로 생성되는지 확인한다. */
    @Test
    void contextLoads() {}
}
