package se.cloudneutral.anomaly.repository;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

public abstract class AbstractSchemaRepository implements SchemaRepository {
    public static final int BATCH_SIZE = 512;

    protected final JdbcTemplate jdbcTemplate;

    @Value("${anomaly.init-file}")
    private String initFile;

    public AbstractSchemaRepository(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void createSchema() {
        Resource resource = new DefaultResourceLoader().getResource(initFile);

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.addScript(resource);
        populator.setCommentPrefixes("--", "#");
        populator.setIgnoreFailedDrops(true);
        populator.setContinueOnError(true);

        DatabasePopulatorUtils.execute(populator, jdbcTemplate.getDataSource());
    }

    @Override
    public String databaseVersion() {
        return jdbcTemplate
                .queryForObject("SELECT version()", String.class);
    }

    @Override
    public String isolationLevel() {
        return jdbcTemplate
                .queryForObject("SHOW transaction_isolation", String.class);
    }
}
