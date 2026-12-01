package com.paylink.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Runs the real migration scripts against H2 (Postgres mode) to catch drift. */
@SpringBootTest
class FlywayMigrationTest {

  @Autowired
  private DataSource dataSource;

  @Test
  void migrationsApplyCleanly() {
    Flyway flyway =
        Flyway.configure()
            .dataSource(dataSource)
            // Hibernate (create-drop) already populates the shared test schema, so the
            // migrations run in their own clean schema instead of H2's "public".
            .schemas("flyway_smoke")
            .locations("classpath:db/migration")
            .load();
    flyway.migrate();
    assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
  }
}
