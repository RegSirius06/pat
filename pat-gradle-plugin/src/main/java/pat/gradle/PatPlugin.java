package pat.gradle;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.tasks.*;
import org.gradle.work.DisableCachingByDefault;
import pat.PatAssets;
import pat.PatValidator;

/** Validation always runs. Export is opt-in and never adds its output to processResources. */
public final class PatPlugin implements Plugin<Project> {
    @Override public void apply(Project project) {
        project.getPluginManager().withPlugin("java", ignored -> {
            var tasks = project.getTasks();
            var checks = tasks.register("validatePat", t -> {
                t.setGroup("verification");
                t.setDescription("Check all PAT source sets before packaging or launching the game");
            });
            var exports = tasks.register("exportPat", t -> {
                t.setGroup("build");
                t.setDescription("Export generated resources for every source set without packaging them");
            });
            project.getExtensions().getByType(SourceSetContainer.class).all(source -> {
                String name = source.getName();
                String suffix = Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Pat";
                var roots = source.getResources().getSourceDirectories();
                var check = tasks.register("validate" + suffix, Validate.class, t -> {
                    t.setGroup("verification");
                    t.setDescription("Validate PAT resources in " + name);
                    t.getRoots().from(roots);
                });
                var export = tasks.register("export" + suffix, Export.class, t -> {
                    t.setGroup("build");
                    t.setDescription("Write generated PAT assets for " + name);
                    t.dependsOn(check);
                    t.getRoots().from(roots);
                    t.getDestination().set(project.getLayout().getBuildDirectory().dir("pat-export/" + name));
                    t.getDestination().disallowChanges();
                });
                checks.configure(t -> t.dependsOn(check));
                exports.configure(t -> t.dependsOn(export));
                String process = source.getProcessResourcesTaskName();
                tasks.matching(t -> t.getName().equals(process)).configureEach(t -> t.dependsOn(check));
            });
            tasks.matching(t -> Set.of("check", "runClient", "runServer", "runData", "runGameTestServer").contains(t.getName()))
                .configureEach(t -> t.dependsOn(checks));
        });
    }

    public abstract static class Inputs extends DefaultTask {
        @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
        public abstract ConfigurableFileCollection getRoots();
        List<Path> paths() {
            return getRoots().getFiles().stream().map(File::toPath).sorted().toList();
        }
    }

    @DisableCachingByDefault(because = "Always validate original resources")
    public abstract static class Validate extends Inputs {
        @TaskAction public void validate() {
            var report = PatValidator.validate(paths());
            report.errors().forEach(error -> getLogger().error(error));
            if (!report.ok()) throw new GradleException(report.summary());
            getLogger().lifecycle(report.summary());
        }
    }

    @DisableCachingByDefault(because = "Small, on-demand development previews")
    public abstract static class Export extends Inputs {
        @OutputDirectory public abstract DirectoryProperty getDestination();
        @Inject protected abstract FileSystemOperations getFs();

        @TaskAction public void exportAssets() throws IOException {
            var roots = paths().stream().map(p -> new PatAssets.AssetRoot(p.toString(), p.resolve("assets"))).toList();
            var result = PatAssets.compile(roots, new PatAssets.Cache(0), error -> getLogger().error(error));
            if (result.failures() > 0) throw new GradleException("PAT export failed");
            var staging = getTemporaryDir().toPath().resolve("generated");
            getFs().delete(s -> s.delete(staging));
            Files.createDirectories(staging);
            for (var key : result.keys()) {
                Path target = staging.resolve("assets").resolve(key.namespace()).resolve(key.path());
                Files.createDirectories(target.getParent());
                try (var in = result.open(key)) { Files.copy(in, target); }
            }
            getFs().sync(s -> { s.from(staging); s.into(getDestination()); });
            getLogger().lifecycle("PAT exported {} generated resources", result.keys().size());
        }
    }
}
