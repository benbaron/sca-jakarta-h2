package org.nonprofitbookkeeping.repository;

import org.flywaydb.core.Flyway;
import org.nonprofitbookkeeping.persistence.MigrationTestConnections;

import javax.sql.DataSource;
import java.util.UUID;

/**
 * Shared in-memory DB setup for repository tests.
 */
public abstract class RepositoryIntegrationSupport extends MigrationTestConnections
{
    protected DataSource migratedDataSource()
    {
        String dbName = "repo_test_" + UUID.randomUUID();
        String url = "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1";
        // H2's in-memory check constraints need the DDL sessions to stay open.
        DataSource ds = migrationDataSource(url);

        Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration", "classpath:db/baseline")
                .load()
                .migrate();

        return ds;
    }
}
