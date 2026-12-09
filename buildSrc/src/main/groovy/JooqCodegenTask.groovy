import org.flywaydb.core.Flyway
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jooq.codegen.GenerationTool
import org.jooq.meta.jaxb.Configuration
import org.jooq.meta.jaxb.Database
import org.jooq.meta.jaxb.Generator
import org.jooq.meta.jaxb.Jdbc
import org.jooq.meta.jaxb.Target
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

abstract class JooqCodegenTask extends DefaultTask {

    @InputDirectory
    abstract DirectoryProperty getMigrationDirectory()

    @OutputDirectory
    abstract DirectoryProperty getOutputDirectory()

    @Input
    abstract Property<String> getGeneratedPackage()

    JooqCodegenTask() {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    void generate() {
        def names = ['CODEGEN_JDBC_URL', 'CODEGEN_DB_USERNAME', 'CODEGEN_DB_PASSWORD']
        def connection = names.collect { System.getenv(it) }
        if (connection.any { it != null }) {
            def missing = names.findAll { !System.getenv(it)?.trim() }
            if (!missing.isEmpty()) {
                throw new GradleException("External codegen database configuration is incomplete. Missing or blank: ${missing.join(', ')}. Set all of ${names.join(', ')}")
            }
            migrateAndGenerate(connection[0], connection[1], connection[2])
            return
        }

        PostgreSQLContainer database = new PostgreSQLContainer(DockerImageName.parse('postgres:16-alpine'))
                .withDatabaseName('ordering_codegen')
                .withUsername('postgres')
                .withPassword('postgres')
        try {
            database.start()
            migrateAndGenerate(database.jdbcUrl, database.username, database.password)
        } finally {
            database.stop()
        }
    }

    private void migrateAndGenerate(String jdbcUrl, String username, String password) {
        Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("filesystem:${migrationDirectory.get().asFile.absolutePath}")
                .load()
                .migrate()

        GenerationTool.generate(new Configuration()
                .withJdbc(new Jdbc()
                        .withDriver('org.postgresql.Driver')
                        .withUrl(jdbcUrl)
                        .withUser(username)
                        .withPassword(password))
                .withGenerator(new Generator()
                        .withDatabase(new Database()
                                .withInputSchema('public')
                                .withExcludes('flyway_schema_history'))
                        .withTarget(new Target()
                                .withPackageName(generatedPackage.get())
                                .withDirectory(outputDirectory.get().asFile.absolutePath)
                                .withClean(true))))
    }
}
