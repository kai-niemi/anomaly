package se.cloudneutral.anomaly.config;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.repository.DefaultSchemaRepository;
import se.cloudneutral.anomaly.repository.MySQLAccountRepository;
import se.cloudneutral.anomaly.repository.MySQLSchemaRepository;
import se.cloudneutral.anomaly.repository.OracleAccountRepository;
import se.cloudneutral.anomaly.repository.OracleSchemaRepository;
import se.cloudneutral.anomaly.repository.PostgresAccountRepository;
import se.cloudneutral.anomaly.repository.PostgresSchemaRepository;
import se.cloudneutral.anomaly.repository.SchemaRepository;

@Configuration
public class RepositoryConfiguration {
    @Bean
    @Profile("crdb")
    public SchemaRepository crdbSchemaRepository(@Autowired
                                                 @Qualifier("schemaDataSource")
                                                 DataSource dataSource) {
        // Ids from unordered_unique_rowid(): the PostgreSQL variant needs account_seq, which only
        // the PostgreSQL schema creates
        return new DefaultSchemaRepository(dataSource);
    }

    @Bean
    @Profile("psql")
    public SchemaRepository psqlSchemaRepository(@Autowired
                                                 @Qualifier("schemaDataSource")
                                                 DataSource dataSource) {
        return new PostgresSchemaRepository(dataSource);
    }

    @Bean
    @Profile(value = {"crdb", "psql"})
    public AccountRepository psqlAccountRepository(@Autowired DataSource dataSource) {
        return new PostgresAccountRepository(dataSource);
    }

    @Bean
    @Profile("mysql")
    public SchemaRepository mysqlSchemaRepository(@Autowired
                                                  @Qualifier("schemaDataSource")
                                                  DataSource dataSource) {
        return new MySQLSchemaRepository(dataSource);
    }

    @Bean
    @Profile("mysql")
    public AccountRepository mysqlAccountRepository(@Autowired DataSource dataSource) {
        return new MySQLAccountRepository(dataSource);
    }

    @Bean
    @Profile("oracle")
    public SchemaRepository oracleSchemaRepository(@Autowired
                                                   @Qualifier("schemaDataSource")
                                                   DataSource dataSource) {
        return new OracleSchemaRepository(dataSource);
    }

    @Bean
    @Profile("oracle")
    public AccountRepository oracleAccountRepository(@Autowired DataSource dataSource) {
        return new OracleAccountRepository(dataSource);
    }
}
