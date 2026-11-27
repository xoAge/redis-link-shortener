package io.github.xoage.shortener.support;

import com.zaxxer.hikari.HikariDataSource;
import io.github.xoage.shortener.db.Database;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Контейнеры запускаются лениво, один раз на JVM. Останавливает их Ryuk после прогона. */
public final class Containers {

    private static JedisPool jedisPool;
    private static HikariDataSource dataSource;

    private Containers() {
    }

    public static synchronized JedisPool redisPool() {
        if (jedisPool == null) {
            GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7"))
                    .withExposedPorts(6379)
                    .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));
            redis.start();
            jedisPool = new JedisPool(redis.getHost(), redis.getMappedPort(6379));
        }
        return jedisPool;
    }

    /** Источник данных уже с применёнными миграциями Flyway. */
    public static synchronized DataSource dataSource() {
        if (dataSource == null) {
            PostgreSQLContainer<?> postgres =
                    new PostgreSQLContainer<>(DockerImageName.parse("postgres:16"));
            postgres.start();
            dataSource = Database.createMigrated(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        }
        return dataSource;
    }

    public static void flushRedis() {
        try (Jedis jedis = redisPool().getResource()) {
            jedis.flushAll();
        }
    }

    public static void clearLinks() {
        try (Connection connection = dataSource().getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM links");
        } catch (SQLException e) {
            throw new IllegalStateException("Не удалось очистить таблицу links", e);
        }
    }
}

