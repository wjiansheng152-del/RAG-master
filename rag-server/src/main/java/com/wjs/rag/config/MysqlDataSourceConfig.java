package com.wjs.rag.config;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

/**
 * 显式注册主数据源（MySQL）并标记 {@link Primary}，避免与 {@link PostgresDataSourceConfig} 的
 * {@code postgresDataSource} 并存时，Spring Boot 因「已有 DataSource」而不再创建 MySQL，
 * 导致 JPA 误连 PostgreSQL、出现 missing table [app_user] 等问题。
 * <p>
 * 说明一：不能对裸 {@link HikariDataSource} 使用 {@code @ConfigurationProperties(prefix="spring.datasource")}，
 * YAML 中的 {@code spring.datasource.url} 不会映射到 Hikari 的 {@code jdbcUrl}。
 * <p>
 * 说明二：若单独暴露 {@code @Bean DataSourceProperties} 再注入到 {@code dataSource(...)} 方法，
 * 在存在框架注册的同名类型 Bean、或 Maven 未开启 {@code -parameters} 导致按参数名匹配失败时，
 * 可能注入到「未绑定 URL」的实例，从而出现 Flyway 能连库而 JPA 的 {@code HikariPool-1} 报
 * {@code jdbcUrl is required with driverClassName} 并退出。此处改为在创建 {@link DataSource} 时
 * 用 {@link Binder} 从 {@link Environment} 一次性绑定 {@code spring.datasource.*}（含 profile 合并结果），
 * 保证与 {@code spring.flyway.url: ${spring.datasource.url}} 解析到的连接串一致。
 */
@Configuration
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MysqlDataSourceConfig {

    /**
     * 主库连接池：供 JPA、默认 JdbcTemplate、未单独指定 URL 时的 Flyway 等使用。
     *
     * @param environment 已激活 profile、合并后的配置环境（含 docker 下的 mysql 主机名等）
     * @return 已正确设置 jdbcUrl 的 Hikari 数据源
     */
    @Bean
    @Primary
    public DataSource dataSource(Environment environment) {
        // 从 Environment 绑定标准前缀，避免与其它 DataSourceProperties Bean 注入歧义
        DataSourceProperties properties =
                Binder.get(environment)
                        .bind("spring.datasource", DataSourceProperties.class)
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "无法绑定 spring.datasource：请检查 application.yml / application-docker.yml 是否配置 url、username、password"));
        return properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
    }
}
