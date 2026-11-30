import org.flywaydb.core.Flyway
import org.gradle.api.DefaultTask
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
        PostgreSQLContainer database = new PostgreSQLContainer(DockerImageName.parse('postgres:16-alpine'))
                .withDatabaseName('ordering_codegen')
                .withUsername('postgres')
                .withPassword('postgres')
        try {
            database.start()
            Flyway.configure()
                    .dataSource(database.jdbcUrl, database.username, database.password)
                    .locations("filesystem:${migrationDirectory.get().asFile.absolutePath}")
                    .load()
                    .migrate()

            GenerationTool.generate(new Configuration()
                    .withJdbc(new Jdbc()
                            .withDriver('org.postgresql.Driver')
                            .withUrl(database.jdbcUrl)
                            .withUser(database.username)
                            .withPassword(database.password))
                    .withGenerator(new Generator()
                            .withDatabase(new Database()
                                    .withInputSchema('public')
                                    .withExcludes('flyway_schema_history'))
                            .withTarget(new Target()
                                    .withPackageName(generatedPackage.get())
                                    .withDirectory(outputDirectory.get().asFile.absolutePath)
                                    .withClean(true))))
        } finally {
            database.stop()
        }
    }
}
