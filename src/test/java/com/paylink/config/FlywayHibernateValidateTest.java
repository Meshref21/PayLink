package com.paylink.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.H2Dialect;
import org.junit.jupiter.api.Test;

/**
 * Composes Flyway with Hibernate — the check that was missing (final-review I-1):
 * the real V1+V2 migration scripts are applied to a fresh dedicated H2 (Postgres
 * mode), then Hibernate schema validation runs over every {@code @Entity} against
 * exactly that schema. Any column-name or column-type drift between the migrations
 * and the entity model (e.g. the timestamptz / user_id bugs this test was written
 * to prevent) fails the build here instead of at first real-Postgres boot.
 *
 * <p>Mechanism: {@code hbm2ddl.auto=validate} on a plain Hibernate bootstrap —
 * {@code MetadataSources#buildMetadata()#buildSessionFactory()} runs the full
 * {@code SchemaValidator} at startup and throws {@code SchemaManagementException}
 * on any drift. This test deliberately does NOT touch the shared Spring test
 * {@code DataSource} or its create-drop schema.</p>
 */
class FlywayHibernateValidateTest {

  /** Dedicated DB, distinct from the shared in-memory "paylink" test datasource. */
  private static final String URL =
      "jdbc:h2:mem:flywayvalidate;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

  @Test
  void flywaySchemaSatisfiesHibernateValidation() throws Exception {
    // 1) Apply the real migration scripts (V1+V2) to the fresh dedicated H2.
    Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

    // 2) Enforce the Instant → TIMESTAMP WITH TIME ZONE invariant (final-review C-1)
    // directly against the migrated catalog: Hibernate 6.6's own validator cannot
    // distinguish bare TIMESTAMP from TIMESTAMP WITH TIME ZONE on H2 (its type-name
    // fallback truncates "timestamp(6) with time zone" to "timestamp"), so the
    // timestamptz regression that ddl-auto=validate would catch on real Postgres
    // is asserted here instead.
    List<String> nonTimestamptz = new ArrayList<>();
    int timestampColumnCount = 0;
    try (Connection connection = DriverManager.getConnection(URL, "sa", "");
        ResultSet columns =
            connection
                .createStatement()
                .executeQuery(
                    "SELECT table_name, column_name, data_type FROM information_schema.columns"
                        + " WHERE table_schema = 'public'"
                        + " AND table_name IN ('users', 'wallets', 'holds', 'ledger_entries')"
                        + " AND data_type LIKE 'timestamp%' ORDER BY table_name, column_name")) {
      while (columns.next()) {
        timestampColumnCount++;
        if (!"timestamp with time zone".equals(columns.getString("data_type"))) {
          nonTimestamptz.add(
              columns.getString("table_name")
                  + "."
                  + columns.getString("column_name")
                  + " -> "
                  + columns.getString("data_type"));
        }
      }
    }
    // users/wallets created_at+updated_at, holds created_at/expires_at/resolved_at,
    // ledger_entries.created_at — nothing else in V1+V2 may be a timestamp column.
    assertThat(timestampColumnCount).isEqualTo(8);
    assertThat(nonTimestamptz)
        .as("Every timestamp column must be TIMESTAMP WITH TIME ZONE")
        .isEmpty();

    // 3) Discover every @Entity class under com.paylink from the compiled classes.
    List<Class<?>> entities;
    try (Stream<Path> files = Files.walk(Path.of("target", "classes", "com", "paylink"))) {
      entities =
          files
              .filter(p -> p.toString().endsWith(".class"))
              .map(
                  p ->
                      p.toString()
                          .replace("target" + File.separator + "classes" + File.separator, "")
                          .replace(".class", "")
                          .replace(File.separator, "."))
              .map(FlywayHibernateValidateTest::loadClass)
              .filter(c -> c.isAnnotationPresent(jakarta.persistence.Entity.class))
              .collect(Collectors.toList());
    }
    // Discovery must have found the real entity model, or the test proves nothing.
    assertThat(entities).isNotEmpty();

    // 3) Bootstrapping a SessionFactory with hbm2ddl.auto=validate against the
    // migrated schema IS the validation: any drift throws at build time.
    StandardServiceRegistry registry =
        new StandardServiceRegistryBuilder()
            .applySetting(AvailableSettings.URL, URL)
            .applySetting(AvailableSettings.DRIVER, "org.h2.Driver")
            .applySetting(AvailableSettings.USER, "sa")
            .applySetting(AvailableSettings.PASS, "")
            .applySetting(AvailableSettings.DIALECT, H2Dialect.class.getName())
            .applySetting(AvailableSettings.HBM2DDL_AUTO, "validate")
            .build();

    MetadataSources sources = new MetadataSources(registry);
    entities.forEach(sources::addAnnotatedClass);

    assertThatCode(() -> sources.buildMetadata().buildSessionFactory().close())
        .doesNotThrowAnyException();
  }

  private static Class<?> loadClass(String name) {
    try {
      return Class.forName(name);
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException("Failed to load compiled class " + name, e);
    }
  }
}
