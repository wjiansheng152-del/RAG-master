package com.wjs.rag.config;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * PostgreSQL 侧 Flyway：与 MySQL 默认 Flyway 分离，迁移脚本位于 classpath:db/migration/postgresql。
 */
@Component
@Order(5)
public class PostgresFlywayRunner implements ApplicationRunner {

    private final DataSource postgresDataSource;

    public PostgresFlywayRunner(@Qualifier("postgresDataSource") DataSource postgresDataSource) {
        this.postgresDataSource = postgresDataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        Flyway.configure()
                .dataSource(postgresDataSource)
                .locations("classpath:db/migration/postgresql")
                .baselineOnMigrate(true)
                .load()
                .migrate();
    }
}
