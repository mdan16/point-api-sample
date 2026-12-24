package com.example.point;

import com.example.point.support.EmbeddedPostgresConfiguration;
import org.springframework.boot.SpringApplication;

/** 組み込み PostgreSQL 付きで起動する。{@code mvn spring-boot:test-run} で使う。終了するとデータは消える。 */
class LocalPointApiApplication {

    public static void main(String[] args) {
        SpringApplication.from(PointApiApplication::main).with(EmbeddedPostgresConfiguration.class).run(args);
    }
}
